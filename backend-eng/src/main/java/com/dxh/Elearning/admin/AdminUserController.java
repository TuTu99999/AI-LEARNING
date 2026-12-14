package com.dxh.Elearning.admin;

import com.dxh.Elearning.dto.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/admin/users") @RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminUserController {
    private final AdminUserService service;
    @GetMapping
    public ApiResponse<AdminUserService.UserPage> list(@RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "ALL") String status, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok(service.list(search, status, page, size));
    }
    @GetMapping("/{id}")
    public ApiResponse<AdminUserService.Detail> detail(@PathVariable Long id) { return ok(service.detail(id)); }
    @PatchMapping("/{id}/lock")
    public ApiResponse<AdminUserService.Detail> lock(@PathVariable Long id, @RequestBody @Valid AdminUserService.LockRequest request) {
        return ok(service.setLock(id, request));
    }
    private <T> ApiResponse<T> ok(T value) { return ApiResponse.<T>builder().code(200).result(value).build(); }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> invalid(org.springframework.web.server.ResponseStatusException error) {
        return org.springframework.http.ResponseEntity.status(error.getStatusCode()).body(ApiResponse.<Void>builder()
                .code(error.getStatusCode().value()).message(error.getReason()).build());
    }
}
