package com.dxh.Elearning.admin;

import com.dxh.Elearning.dto.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/admin/overview") @RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminOverviewController {
    private final AdminOverviewService service;
    @GetMapping
    public ApiResponse<AdminOverviewService.Overview> overview() {
        return ApiResponse.<AdminOverviewService.Overview>builder().code(200).result(service.overview()).build();
    }
}
