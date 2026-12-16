package com.campus.notify.repository;

import com.campus.notify.entity.PushTask;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface PushTaskRepository extends JpaRepository<PushTask, Long> {
    List<PushTask> findByStatusAndPlannedAtBeforeOrderByUserIdAscPlannedAtAsc(String status, LocalDateTime time);

    List<PushTask> findByStatusOrderByPlannedAtAsc(String status);

    /** 管理端任务列表: 限制返回条数, 避免一次性全量加载 */
    List<PushTask> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(String status);

    long countByNoticeId(Long noticeId);
}
