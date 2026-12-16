package com.campus.notify.repository;

import com.campus.notify.entity.NoticeVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NoticeVersionRepository extends JpaRepository<NoticeVersion, Long> {
    List<NoticeVersion> findByNoticeIdOrderByVersionNoDesc(Long noticeId);

    long countByNoticeId(Long noticeId);
}
