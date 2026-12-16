package com.campus.notify.repository;

import com.campus.notify.entity.UserBehavior;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface UserBehaviorRepository extends JpaRepository<UserBehavior, Long> {
    List<UserBehavior> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<UserBehavior> findByUserIdAndType(Long userId, String type);

    List<UserBehavior> findByUserIdAndCreatedAtAfter(Long userId, LocalDateTime time);

    long countByUserIdAndNoticeId(Long userId, Long noticeId);
}
