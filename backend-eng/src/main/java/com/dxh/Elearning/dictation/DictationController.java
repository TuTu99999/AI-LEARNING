package com.dxh.Elearning.dictation;

import com.dxh.Elearning.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController @RequestMapping("/dictation") @RequiredArgsConstructor
public class DictationController {
    private final DictationCatalog catalog;
    private final DictationService service;
    @GetMapping("/lessons") public ApiResponse<List<DictationCatalog.Lesson>> lessons(@RequestParam(defaultValue="false") boolean includeArchived) {
        return ApiResponse.<List<DictationCatalog.Lesson>>builder().code(200).result(catalog.all(includeArchived)).build();
    }
    @GetMapping("/sessions") public ApiResponse<List<DictationService.Saved>> sessions() {
        return ApiResponse.<List<DictationService.Saved>>builder().code(200).result(service.list()).build();
    }
    @PutMapping("/sessions/{id}") public ApiResponse<DictationService.Saved> save(@PathVariable String id, @Valid @RequestBody DictationService.Snapshot request) {
        return ApiResponse.<DictationService.Saved>builder().code(200).result(service.save(id, request)).build();
    }
    @GetMapping("/audio/{lessonId}/{index}") public ResponseEntity<Resource> audio(@PathVariable String lessonId, @PathVariable int index) {
        var lesson = catalog.lesson(lessonId);
        if (index < 0 || index >= lesson.sentences().size()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Resource file = catalog.audio(lessonId,index);
        if (!file.exists()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/wav"))
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(7)).cachePrivate()).body(file);
    }
    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class, org.springframework.dao.DataIntegrityViolationException.class})
    public ResponseEntity<ApiResponse<Void>> conflict() {
        return ResponseEntity.status(409).body(ApiResponse.<Void>builder().code(409).message("Tiến độ vừa thay đổi. Hãy tải lại lượt học.").build());
    }
}
