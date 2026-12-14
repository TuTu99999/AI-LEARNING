package com.dxh.Elearning.admin;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AccountActionRepository extends JpaRepository<AccountAction, Long> {
    List<AccountAction> findTop20ByUserIdOrderByCreatedAtDescIdDesc(Long userId);
    List<AccountAction> findTop8ByOrderByCreatedAtDescIdDesc();
}
