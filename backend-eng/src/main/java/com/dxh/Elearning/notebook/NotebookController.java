package com.dxh.Elearning.notebook;

import com.dxh.Elearning.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/learning/notebook") @RequiredArgsConstructor
public class NotebookController {
    private final NotebookService notebook;
    @ExceptionHandler({org.springframework.web.server.ResponseStatusException.class, org.springframework.dao.OptimisticLockingFailureException.class, org.springframework.dao.DataIntegrityViolationException.class})
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> conflict(Exception error) {
        var status = error instanceof org.springframework.web.server.ResponseStatusException exception ? exception.getStatusCode() : org.springframework.http.HttpStatus.CONFLICT;
        return org.springframework.http.ResponseEntity.status(status).body(ApiResponse.<Void>builder().code(status.value()).message("Notebook data could not be saved; download and check your version").build());
    }
    @GetMapping public ApiResponse<List<NotebookService.Item>> download(@RequestParam(defaultValue="false") boolean includeDeleted) {
        return ApiResponse.<List<NotebookService.Item>>builder().code(200).result(notebook.download(includeDeleted)).build();
    }
    @PutMapping public ApiResponse<NotebookService.Item> save(@Valid @RequestBody NotebookService.Upload request) {
        return ApiResponse.<NotebookService.Item>builder().code(200).result(notebook.save(request)).build();
    }
    @DeleteMapping("/{id}") public ApiResponse<NotebookService.Item> delete(@PathVariable String id) {
        return ApiResponse.<NotebookService.Item>builder().code(200).result(notebook.delete(id)).build();
    }
}
