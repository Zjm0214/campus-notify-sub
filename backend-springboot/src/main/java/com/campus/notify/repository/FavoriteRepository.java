package com.campus.notify.repository;

import com.campus.notify.entity.Favorite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<Favorite, Long> {
    List<Favorite> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<Favorite> findByUserIdAndNoticeId(Long userId, Long noticeId);

    boolean existsByUserIdAndNoticeId(Long userId, Long noticeId);

    long countByNoticeId(Long noticeId);
}
