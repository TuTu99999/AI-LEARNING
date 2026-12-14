package com.dxh.Elearning.admin.resources;

import com.dxh.Elearning.dictation.DictationRepository;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

@Service @RequiredArgsConstructor
public class LearningResourceService {
    public record Write(@NotNull JsonNode content, boolean published, @Min(0) long version) {}
    public record View(String id, String type, JsonNode content, boolean published, boolean archived, long version, Instant updatedAt) {}
    private final LearningResourceRepository repository;
    private final DictationRepository attempts;
    private final ObjectMapper mapper;
    private final LearningAudio audioFiles;

    public static void type(String type) { if (!Set.of("dictation","conversation").contains(type)) throw bad("Loại tài nguyên không hợp lệ."); }
    public JsonNode content(LearningResource row) {
        try { return mapper.readTree(row.getContent()); } catch(Exception error) { throw new IllegalStateException("Invalid learning resource",error); }
    }
    public List<JsonNode> available(String type, boolean includeArchived) {
        type(type);
        Set<String> used=includeArchived&&type.equals("dictation")?new HashSet<>(attempts.findDistinctLessonIds()):Set.of();
        return repository.findByResourceTypeOrderByResourceId(type).stream()
                .filter(row -> row.isPublished() && !row.isArchived() || includeArchived && (row.isArchived() || used.contains(row.getResourceId())))
                .map(row -> { ObjectNode json=(ObjectNode)content(row).deepCopy(); json.put("archived",row.isArchived()||!row.isPublished()); return (JsonNode)json; }).toList();
    }
    public JsonNode scenario(String id, boolean allowArchived) {
        var row=repository.findById("conversation:"+id).orElseThrow(()->bad("Không tìm thấy tình huống."));
        if (!allowArchived && (!row.isPublished() || row.isArchived())) throw bad("Tình huống chưa mở để luyện tập.");
        return content(row);
    }
    public Map<String,Object> conversationCatalog() {
        return Map.of("scenarios", available("conversation",false), "levels", List.of("EASY","MEDIUM","HARD"), "version","managed-conversation-v1");
    }
    public Page<View> page(String type, boolean archived, String search, int page, int size) {
        type(type);
        if(page<0 || size<1 || size>50 || search.length()>160) throw bad("Phân trang không hợp lệ.");
        return repository.findByResourceTypeAndArchivedAndSearchTextContainingIgnoreCase(type,archived,search,
                PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"updatedAt"))).map(this::view);
    }
    @Transactional
    public View save(String type, String id, Write request) {
        type(type);
        if(!id.matches(type.equals("conversation")?"[a-z0-9-]{1,30}":"[a-z0-9-]{1,80}")) throw bad("Mã chỉ gồm chữ thường, số và dấu gạch ngang.");
        JsonNode json=request.content().deepCopy();
        if(!json.isObject()) throw bad("Nội dung không hợp lệ.");
        ((ObjectNode)json).put("id",id);
        if(json.path("description").isNull()||json.path("description").isMissingNode())((ObjectNode)json).put("description","");
        validate(type,json,request.published());
        var old=repository.findById(type+":"+id);
        if(old.isPresent() && old.get().getVersion()!=request.version()) throw conflict();
        if(old.isEmpty() && request.version()!=0) throw conflict();
        if(type.equals("dictation") && old.isPresent() && attempts.existsByLessonId(id)) {
            var previous=content(old.get()).get("sentences"); var next=json.get("sentences");
            boolean changed=previous.size()!=next.size();
            if(!changed) for(int i=0;i<previous.size();i++) changed|=!previous.get(i).get("text").equals(next.get(i).get("text"));
            if(changed) throw new ResponseStatusException(HttpStatus.CONFLICT,"Bài đã có lịch sử học. Hãy tạo bài mới để thay nội dung câu nghe.");
        }
        var row=old.orElseGet(LearningResource::new);
        if(row.isArchived()) throw bad("Hãy khôi phục tài nguyên trước khi chỉnh sửa.");
        row.setId(type+":"+id);row.setResourceType(type);row.setResourceId(id);row.setContent(json.toString());
        row.setSearchText(searchText(json));
        row.setPublished(request.published());row.setUpdatedAt(Instant.now());
        return view(repository.saveAndFlush(row));
    }
    @Transactional
    public View archive(String type,String id,long version,boolean archived) {
        type(type);var row=repository.findById(type+":"+id).orElseThrow(()->bad("Không tìm thấy tài nguyên."));
        if(row.getVersion()!=version) throw conflict();
        row.setArchived(archived); if(archived) row.setPublished(false);row.setUpdatedAt(Instant.now());
        return view(repository.saveAndFlush(row));
    }
    public void validate(String type,JsonNode json,boolean publish) {
        allowed(json,type.equals("dictation")?Set.of("id","title","topic","level","description","sentences"):Set.of("id","title","description","role","opening","objectives"));
        text(json,"title",160); text(json,"description",500,false);
        if(type.equals("dictation")) {
            text(json,"topic",80); if(!Set.of("EASY","MEDIUM","HARD").contains(json.path("level").asText())) throw bad("Trình độ không hợp lệ.");
            array(json,"sentences",1,20);
            for(var sentence:json.get("sentences")) {
                allowed(sentence,Set.of("text","translation","audio"));
                text(sentence,"text",1000);text(sentence,"translation",1500);
                var audio=sentence.path("audio").asText("");
                if(!audio.isBlank() && !audio.matches("[a-f0-9-]{36}\\.wav")) throw bad("Tên audio không hợp lệ.");
                if(!audio.isBlank() && !audioFiles.exists(audio)) throw bad("Chưa tìm thấy audio đã tải lên.");
                if(publish && audio.isBlank()) {
                    String id=json.path("id").asText();int index=0;for(var candidate:json.get("sentences")){if(candidate==sentence)break;index++;}
                    if(!id.matches("[a-z0-9-]{1,80}") || !new ClassPathResource("dictation/audio/"+id+"/"+index+".wav").exists()) throw bad("Cần audio cho từng câu trước khi xuất bản.");
                }
            }
        } else {
            text(json,"role",160);text(json,"opening",700);array(json,"objectives",1,3);
            var ids=new HashSet<String>();
            for(var objective:json.get("objectives")) {
                allowed(objective,Set.of("id","label"));
                text(objective,"id",30);text(objective,"label",160);
                if(!objective.path("id").asText().matches("[a-z0-9-]{1,30}") || !ids.add(objective.get("id").asText())) throw bad("Mã nhiệm vụ không hợp lệ hoặc bị trùng.");
            }
        }
    }
    private static void text(JsonNode node,String field,int limit){text(node,field,limit,true);}
    private static void text(JsonNode node,String field,int limit,boolean required){var value=node.path(field);if((required && (!value.isTextual()||value.asText().isBlank()))||(!value.isMissingNode()&&!value.isNull()&&(!value.isTextual()||value.asText().length()>limit)))throw bad("Trường "+field+" không hợp lệ (tối đa "+limit+" ký tự).");}
    private static void array(JsonNode node,String field,int min,int max){var value=node.path(field);if(!value.isArray()||value.size()<min||value.size()>max)throw bad("Số mục "+field+" phải từ "+min+" đến "+max+".");}
    private static void allowed(JsonNode node,Set<String> fields){if(!node.isObject())throw bad("Mỗi mục phải là một đối tượng.");node.fieldNames().forEachRemaining(key->{if(!fields.contains(key))throw bad("Trường không hợp lệ: "+key);});}
    public static String searchText(JsonNode content){return String.join(" ",content.path("id").asText(""),content.path("title").asText(""),content.path("topic").asText(""),content.path("role").asText(""),content.path("description").asText(""));}
    private View view(LearningResource row){return new View(row.getResourceId(),row.getResourceType(),content(row),row.isPublished(),row.isArchived(),row.getVersion(),row.getUpdatedAt());}
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"Dữ liệu vừa thay đổi. Hãy tải lại trước khi lưu.");}
}
