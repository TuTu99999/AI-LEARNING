package com.dxh.Elearning.admin;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.repo.UserRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

@Service @RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminUserService {
    private final UserRepository users;
    private final AccountActionRepository actions;

    public record UserView(Long id, String username, String fullName, String email, String phoneNumber,
                           LocalDate dob, String gender, Double bandsTarget, boolean verified, boolean locked,
                           boolean mfaEnabled, List<String> roles, Instant createdAt) {}
    public record UserPage(List<UserView> items, long totalElements, int totalPages, int page, int size) {}
    public record ActionView(String actor, String action, String reason, Instant time) {}
    public record Detail(UserView user, List<ActionView> history) {}
    public record LockRequest(@NotNull(message = "INVALID_REQUEST") Boolean locked,
                              @NotBlank(message = "INVALID_REQUEST") @Size(max = 500, message = "INVALID_REQUEST") String reason) {}

    @Transactional(readOnly = true)
    public UserPage list(String query, String status, int page, int size) {
        if (page < 1 || size < 1 || size > 100 || query.length() > 100) throw bad("Bộ lọc không hợp lệ.");
        Specification<User> spec = (root, cq, cb) -> cb.conjunction();
        if (!query.isBlank()) {
            String text = "%" + query.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, cq, cb) -> cb.or(cb.like(cb.lower(root.get("username")), text, '\\'),
                    cb.like(cb.lower(root.get("email")), text, '\\'), cb.like(cb.lower(root.get("fullName")), text, '\\')));
        }
        spec = switch (status) {
            case "ALL" -> spec;
            case "LOCKED" -> spec.and((r, q, cb) -> cb.isTrue(r.get("accountLocked")));
            case "ACTIVE" -> spec.and((r, q, cb) -> cb.and(cb.isFalse(r.get("accountLocked")), cb.isTrue(r.get("enabled"))));
            case "UNVERIFIED" -> spec.and((r, q, cb) -> cb.and(cb.isFalse(r.get("accountLocked")), cb.or(cb.isFalse(r.get("enabled")), cb.isNull(r.get("enabled")))));
            default -> throw bad("Trạng thái không hợp lệ.");
        };
        var result = users.findAll(spec, PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "id")));
        return new UserPage(result.map(this::view).getContent(), result.getTotalElements(), result.getTotalPages(), page, size);
    }

    @Transactional(readOnly = true)
    public Detail detail(Long id) {
        var user = users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
        return detail(user);
    }

    @Transactional
    public Detail setLock(Long id, LockRequest request) {
        if (request.locked() == null || request.reason() == null || request.reason().isBlank() || request.reason().length() > 500) throw bad("Vui lòng nhập lý do từ 1–500 ký tự.");
        var user = users.findForAccountUpdate(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản."));
        String actor = SecurityContextHolder.getContext().getAuthentication().getName();
        if (actor.equals(user.getUsername()) || roles(user).contains("ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không thể khóa hoặc mở khóa tài khoản quản trị viên tại đây.");
        }
        if (user.isAccountLocked() != request.locked()) {
            user.setAccountLocked(request.locked());
            user.setAuthVersion(user.getAuthVersion() + 1);
            users.saveAndFlush(user);
            var event = new AccountAction();
            event.setUserId(user.getId()); event.setActor(actor); event.setAction(request.locked() ? "LOCK" : "UNLOCK");
            event.setReason(request.reason().trim()); event.setCreatedAt(Instant.now());
            actions.saveAndFlush(event);
        }
        return detail(user);
    }

    private Detail detail(User user) {
        return new Detail(view(user), actions.findTop20ByUserIdOrderByCreatedAtDescIdDesc(user.getId()).stream()
                .map(a -> new ActionView(a.getActor(), a.getAction(), a.getReason(), a.getCreatedAt())).toList());
    }
    private List<String> roles(User user) {
        return user.getRoles() == null ? List.of() : user.getRoles().stream().map(r -> r.getName()).sorted().toList();
    }
    private UserView view(User u) {
        return new UserView(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), u.getPhoneNumber(), u.getDob(),
                u.getGender() == null ? null : u.getGender().name(), u.getBandsTarget(), Boolean.TRUE.equals(u.getEnabled()),
                u.isAccountLocked(), Boolean.TRUE.equals(u.getIs2faEnabled()), roles(u),
                u.getCreatedAt() == null ? null : u.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant());
    }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
