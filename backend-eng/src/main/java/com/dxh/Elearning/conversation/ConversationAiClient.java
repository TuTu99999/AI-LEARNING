package com.dxh.Elearning.conversation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@Component
public class ConversationAiClient {
    private final RestTemplate http;
    private final String base;
    public ConversationAiClient(@Value("${ielts-sensei.service.url:http://localhost:5000}") String base) {
        this.base=base;
        var factory=new SimpleClientHttpRequestFactory(); factory.setConnectTimeout(3000); factory.setReadTimeout(90000);
        http=new RestTemplate(factory);
    }
    public Map<String,Object> catalog() { return get("/catalog"); }
    public byte[] speech(String text) {
        try {
            return http.postForObject(base + "/internal/conversation/speech", Map.of("text", text), byte[].class);
        } catch (RestClientException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Giọng AI chưa sẵn sàng.");
        }
    }
    @SuppressWarnings("unchecked") private Map<String,Object> get(String path) {
        try { return http.getForObject(base+"/internal/conversation"+path, Map.class); }
        catch (RestClientException e) { throw unavailable(); }
    }
    @SuppressWarnings("unchecked") public Map<String,Object> respond(Map<String,Object> body) {
        try { return http.postForObject(base+"/internal/conversation/respond", body, Map.class); }
        catch (HttpStatusCodeException e) { throw new ResponseStatusException(e.getStatusCode().value()==400 ? HttpStatus.BAD_REQUEST : HttpStatus.BAD_GATEWAY, "AI chưa trả lời được. Hãy thử lại lượt này."); }
        catch (RestClientException e) { throw unavailable(); }
    }
    @SuppressWarnings("unchecked") public Map<String,Object> transcribe(byte[] audio) {
        var resource=new ByteArrayResource(audio) { @Override public String getFilename() { return "turn.m4a"; } };
        var partHeaders=new HttpHeaders(); partHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        var body=new LinkedMultiValueMap<String,Object>(); body.add("audio",new HttpEntity<>(resource,partHeaders));
        var headers=new HttpHeaders(); headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        try { return http.postForObject(base+"/internal/conversation/transcribe",new HttpEntity<>(body,headers),Map.class); }
        catch (HttpStatusCodeException e) {
            if (e.getStatusCode().value()==422 || e.getStatusCode().value()==413) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Chưa nghe rõ lời nói. Hãy thu lại từ 0,5 đến 60 giây.");
            throw unavailable();
        } catch (RestClientException e) { throw unavailable(); }
    }
    private static ResponseStatusException unavailable() { return new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Dịch vụ hội thoại đang bận. Dữ liệu phiên vẫn được giữ; hãy thử lại."); }
}
