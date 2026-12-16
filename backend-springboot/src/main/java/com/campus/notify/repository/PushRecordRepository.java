package com.campus.notify.repository;

import com.campus.notify.entity.PushRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface PushRecordRepository extends JpaRepository<PushRecord, Long> {
    List<PushRecord> findBySentAtAfter(LocalDateTime time);

    long countBySuccess(boolean success);

    long countBySentAtAfter(LocalDateTime time);
}
