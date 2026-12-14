package com.dxh.Elearning.conversation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;

public interface ConversationRepository extends JpaRepository<ConversationSession,String> {
    List<ConversationSession> findTop50ByUserIdOrderByUpdatedAtDesc(Long userId);
    Optional<ConversationSession> findByIdAndUserId(String id, Long userId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ConversationSession s where s.id=:id and s.userId=:owner")
    Optional<ConversationSession> lockOwned(@Param("id") String id, @Param("owner") Long owner);
}
