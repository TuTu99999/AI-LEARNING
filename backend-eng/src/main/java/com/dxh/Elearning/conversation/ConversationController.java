package com.dxh.Elearning.conversation;

import com.dxh.Elearning.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static com.dxh.Elearning.conversation.ConversationModels.*;

@RestController @RequestMapping("/learning/conversations") @RequiredArgsConstructor
public class ConversationController {
    private final ConversationService service;
    @GetMapping("/catalog") public ApiResponse<Map<String,Object>> catalog(){ return ok(service.catalog()); }
    @GetMapping public ApiResponse<List<Session>> history(){ return ok(service.history()); }
    @PostMapping public ApiResponse<Session> start(@Valid @RequestBody Start request){ return ok(service.start(request)); }
    @GetMapping("/{id}") public ApiResponse<Session> get(@PathVariable String id){ return ok(service.get(id)); }
    @GetMapping(value="/{id}/voice/{eventId}", produces="audio/wav")
    public ResponseEntity<byte[]> voice(@PathVariable String id, @PathVariable String eventId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.speech(id, eventId));
    }
    @PostMapping("/{id}/actions") public ApiResponse<Session> action(@PathVariable String id,@Valid @RequestBody Request request){ return ok(service.process(id,request,null)); }
    @PostMapping(value="/{id}/audio",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Session> audio(@PathVariable String id,@RequestPart("request") @Valid Request request,@RequestPart("audio") MultipartFile audio) throws java.io.IOException {
        if(audio.isEmpty() || audio.getSize()>8*1024*1024) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Audio trống hoặc quá lớn.");
        return ok(service.process(id,request,audio.getBytes()));
    }
    @ExceptionHandler({ResponseStatusException.class,org.springframework.dao.OptimisticLockingFailureException.class,org.springframework.dao.DataIntegrityViolationException.class})
    public ResponseEntity<ApiResponse<Void>> error(Exception error) {
        var status=error instanceof ResponseStatusException value?value.getStatusCode():HttpStatus.CONFLICT;
        var message=error instanceof ResponseStatusException value?value.getReason():"Phiên vừa thay đổi. Hãy tải lại.";
        return ResponseEntity.status(status).body(ApiResponse.<Void>builder().code(status.value()).message(message).build());
    }
    private <T> ApiResponse<T> ok(T value){ return ApiResponse.<T>builder().code(200).result(value).build(); }
}
