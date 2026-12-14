package com.dxh.Elearning.conversation;

import com.dxh.Elearning.learning.ReviewService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import java.security.MessageDigest;
import static com.dxh.Elearning.conversation.ConversationModels.*;

/** Short DB claims fence concurrent calls; no transaction is held during ASR/LLM. */
@Service @RequiredArgsConstructor
public class ConversationService {
    private final ConversationRepository repository;
    private final ReviewService users;
    private final ConversationAiClient ai;
    private final ObjectMapper mapper;
    private final PlatformTransactionManager transactions;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.dxh.Elearning.admin.resources.LearningResourceService resources;
    private volatile Map<String,Object> cachedCatalog;
    public Map<String,Object> catalog() {
        if(resources!=null)return resources.conversationCatalog();
        var result=cachedCatalog;
        if(result==null) synchronized(this) { if(cachedCatalog==null) cachedCatalog=ai.catalog(); result=cachedCatalog; }
        return result;
    }
    public List<Session> history() { return repository.findTop50ByUserIdOrderByUpdatedAtDesc(users.currentUser().getId()).stream().map(item -> {
        var value=view(item);
        return new Session(value.id(),value.scenarioId(),value.level(),value.status(),List.of(),value.objectives(),value.createdAt(),value.updatedAt(),value.processing(),value.turnCount(),value.scenario());
    }).toList(); }
    public Session get(String id) { return view(owned(id,users.currentUser().getId(),false)); }
    public byte[] speech(String id, String eventId) {
        var item = owned(id, users.currentUser().getId(), false);
        String text;
        if ("opening".equals(eventId)) {
            if(resources!=null) text=readScenario(item).path("opening").asText();
            else {
            var scenarios = (List<?>) catalog().get("scenarios");
            text = scenarios.stream().filter(value -> value instanceof Map<?,?> map && item.getScenarioId().equals(map.get("id")))
                .map(value -> Objects.toString(((Map<?,?>) value).get("opening"), "")).findFirst().orElseThrow(ConversationService::missing);
            }
        } else {
            text = events(item).stream().filter(event -> event.id().equals(eventId) &&
                    Set.of("TURN", "HINT", "REPHRASE").contains(event.action()))
                .map(Event::reply).findFirst().orElseThrow(ConversationService::missing);
        }
        if (text.isBlank() || text.length() > 700) throw bad("Câu trả lời không phù hợp để phát tiếng.");
        return ai.speech(text);
    }
    public Session start(Start request) {
        Long owner=users.currentUser().getId();
        return tx(() -> {
            var existing=repository.findById(request.requestId());
            if(existing.isPresent()) {
                var item=existing.get();
                if(!owner.equals(item.getUserId())) throw missing();
                if(!request.scenarioId().equals(item.getScenarioId()) || !request.level().equals(item.getLevel())) throw conflict("Mã phiên đã dùng cho lựa chọn khác.");
                return view(item);
            }
            var item=new ConversationSession(); item.setId(request.requestId()); item.setUserId(owner);
            if(resources!=null)item.setScenarioSnapshot(resources.scenario(request.scenarioId(),false).toString());
            item.setScenarioId(request.scenarioId()); item.setLevel(request.level()); item.setCreatedAt(Instant.now()); item.setUpdatedAt(Instant.now());
            return view(repository.saveAndFlush(item));
        });
    }
    public Session process(String id, Request request, byte[] audio) {
        Long owner=users.currentUser().getId();
        String fingerprint=hash(request.action()+"\n"+Objects.toString(request.targetId(),"")+"\n"+Objects.toString(request.text(),"")+"\n"+(audio==null?"":HexFormat.of().formatHex(digest(audio))));
        String claim=UUID.randomUUID().toString();
        ConversationSession claimed=tx(() -> {
            var item=owned(id,owner,true);
            var duplicate=events(item).stream().filter(e -> e.id().equals(request.requestId())).findFirst();
            if(duplicate.isPresent()) {
                if(!duplicate.get().fingerprint().equals(fingerprint)) throw conflict("Mã lượt đã được dùng cho nội dung khác.");
                return null;
            }
            if(item.getActiveRequest()!=null && item.getLeaseUntil()!=null && item.getLeaseUntil().isAfter(Instant.now())) throw conflict("Lượt trước đang được xử lý. Vui lòng chờ.");
            if(item.getStatus().equals("FINISHED") && !Set.of("COACH","RETRY").contains(request.action())) throw conflict("Phiên đã kết thúc.");
            if(request.action().equals("TURN") && events(item).stream().filter(e->e.action().equals("TURN")).count()>=10) throw conflict("Đã đủ 10 lượt. Hãy xem tổng kết.");
            if(Set.of("COACH","RETRY").contains(request.action()) && events(item).stream().noneMatch(e->e.id().equals(request.targetId()) && e.action().equals("TURN"))) throw missing();
            if(audio!=null && !Set.of("TURN","RETRY").contains(request.action())) throw bad("Audio chỉ dùng cho lượt nói hoặc luyện lại.");
            if(events(item).size()>=60) throw conflict("Phiên đã đạt giới hạn hỗ trợ.");
            item.setActiveRequest(claim); item.setLeaseUntil(Instant.now().plusSeconds(300)); repository.saveAndFlush(item);
            return item;
        });
        if(claimed==null) return view(owned(id,owner,false));
        long started=System.nanoTime();
        try {
            Map<String,Object> timings=new LinkedHashMap<>();
            String text=Objects.toString(request.text(),"").trim();
            if(audio!=null) {
                var asr=ai.transcribe(audio); text=Objects.toString(asr.get("text"),"").trim();
                if(asr.get("timings_ms") instanceof Map<?,?> values) values.forEach((k,v)->timings.put(k.toString(),v));
            }
            if(Set.of("TURN","RETRY").contains(request.action()) && (text.isBlank() || text.length()>1500)) throw bad("Lời nói trống hoặc quá dài. Hãy thử lại.");
            var dialogue=events(claimed).stream().filter(e->e.action().equals("TURN")).map(e->Map.<String,Object>of("id",e.id(),"text",e.text(),"reply",e.reply(),"assisted",false)).toList();
            var body=new LinkedHashMap<String,Object>();
            body.put("scenario_id",claimed.getScenarioId()); body.put("level",claimed.getLevel()); body.put("action",request.action());
            if(resources!=null)body.put("scenario_spec",readScenario(claimed));
            body.put("turns",dialogue); body.put("objectives",objectives(claimed)); body.put("turn_id",request.requestId());
            body.put("target_id",Objects.toString(request.targetId(),"")); body.put("text",request.action().equals("TURN")?text:"");
            body.put("retry_text",request.action().equals("RETRY")?text:"");
            var result=ai.respond(body);
            if(result==null) throw bad("Thiếu phản hồi từ AI.");
            if(result.get("timings_ms") instanceof Map<?,?> values) values.forEach((k,v)->timings.put(k.toString(),v));
            timings.put("server_total",Math.round((System.nanoTime()-started)/1_000_000.0));
            String transcript=text;
            return tx(() -> {
                var item=owned(id,owner,true);
                if(!claim.equals(item.getActiveRequest())) throw conflict("Kết quả cũ đã hết hiệu lực. Hãy tải lại phiên.");
                var values=new ArrayList<>(events(item));
                values.add(new Event(request.requestId(),request.action(),transcript,Objects.toString(result.get("reply"),""),request.targetId(),fingerprint,result,timings,Instant.now()));
                item.setEvents(json(values));
                if(request.action().equals("TURN") && result.get("objective_updates") instanceof List<?> updates) {
                    var completed=new LinkedHashMap<String,Map<String,Object>>();
                    objectives(item).forEach(value->completed.put(value.get("objective_id").toString(),value));
                    for(Object update:updates) {
                        @SuppressWarnings("unchecked") var value=(Map<String,Object>)update;
                        completed.put(value.get("objective_id").toString(),value);
                    }
                    item.setObjectives(json(completed.values()));
                }
                if(request.action().equals("FINISH")) item.setStatus("FINISHED");
                item.setActiveRequest(null); item.setLeaseUntil(null); item.setUpdatedAt(Instant.now());
                return view(repository.saveAndFlush(item));
            });
        } catch(RuntimeException error) {
            tx(() -> { var item=owned(id,owner,true); if(claim.equals(item.getActiveRequest())) {item.setActiveRequest(null);item.setLeaseUntil(null);repository.save(item);} return null; });
            throw error;
        }
    }
    private ConversationSession owned(String id,Long owner,boolean lock) {
        return (lock?repository.lockOwned(id,owner):repository.findByIdAndUserId(id,owner)).orElseThrow(ConversationService::missing);
    }
    List<Event> events(ConversationSession item) {
        try { return mapper.readValue(item.getEvents(),new TypeReference<>(){}); } catch(Exception e) { throw new IllegalStateException("Invalid stored conversation",e); }
    }
    List<Map<String,Object>> objectives(ConversationSession item) {
        try { return mapper.readValue(item.getObjectives(),new TypeReference<>(){}); } catch(Exception e) { throw new IllegalStateException("Invalid stored objectives",e); }
    }
    private Session view(ConversationSession item) {
        var values=events(item);
        return new Session(item.getId(),item.getScenarioId(),item.getLevel(),item.getStatus(),values,objectives(item),item.getCreatedAt(),item.getUpdatedAt(),item.getLeaseUntil()!=null && item.getLeaseUntil().isAfter(Instant.now()),(int)values.stream().filter(e->e.action().equals("TURN")).count(),resources==null?null:readScenario(item));
    }
    private String json(Object value) { try{return mapper.writeValueAsString(value);} catch(Exception e){throw new IllegalArgumentException(e);} }
    private com.fasterxml.jackson.databind.JsonNode readScenario(ConversationSession item){
        if(item.getScenarioSnapshot()==null)return resources.scenario(item.getScenarioId(),true);
        try{return mapper.readTree(item.getScenarioSnapshot());}catch(Exception error){throw new IllegalStateException("Invalid scenario snapshot",error);}
    }
    private <T> T tx(java.util.function.Supplier<T> work) { return new TransactionTemplate(transactions).execute(status->work.get()); }
    private static byte[] digest(byte[] value) { try {return MessageDigest.getInstance("SHA-256").digest(value);} catch(Exception e){throw new IllegalStateException(e);} }
    private static String hash(String value) { return HexFormat.of().formatHex(digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy phiên hoặc lượt nói."); }
    private static ResponseStatusException conflict(String text) { return new ResponseStatusException(HttpStatus.CONFLICT,text); }
    private static ResponseStatusException bad(String text) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,text); }
}
