package com.campus.notify.repository;

import com.campus.notify.entity.Notice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    @Query("""
            select n from Notice n
            where (:status is null or n.status = :status)
              and (:category is null or n.category = :category)
              and (:publisherId is null or n.publisherId = :publisherId)
              and (:kw is null or n.title like concat('%', :kw, '%') or n.content like concat('%', :kw, '%'))
            order by n.createdAt desc
            """)
    Page<Notice> search(@Param("status") String status,
                        @Param("category") String category,
                        @Param("publisherId") Long publisherId,
                        @Param("kw") String keyword,
                        Pageable pageable);

    /**
     * MySQL 全文索引检索(keyword >= 2 字时使用, 避免 like '%kw%' 全表扫描)。
     * 索引定义见 sql/init.sql: FULLTEXT KEY ft_notice_text (title, content) WITH PARSER ngram。
     * 非 MySQL 环境或索引缺失时由 Service 降级回 search()。
     */
    @Query(value = """
            select * from notice n
            where (:status is null or n.status = :status)
              and (:category is null or n.category = :category)
              and (:publisherId is null or n.publisher_id = :publisherId)
              and match(n.title, n.content) against (:kw in natural language mode)
            order by n.created_at desc
            """,
            countQuery = """
            select count(*) from notice n
            where (:status is null or n.status = :status)
              and (:category is null or n.category = :category)
              and (:publisherId is null or n.publisher_id = :publisherId)
              and match(n.title, n.content) against (:kw in natural language mode)
            """,
            nativeQuery = true)
    Page<Notice> searchFulltext(@Param("status") String status,
                                @Param("category") String category,
                                @Param("publisherId") Long publisherId,
                                @Param("kw") String keyword,
                                Pageable pageable);

    /** 浏览量原子自增, 避免读改写丢失并发更新 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Notice n set n.viewCount = coalesce(n.viewCount, 0) + 1 where n.id = :id")
    int incrementViewCount(@Param("id") Long id);

    List<Notice> findByStatusOrderByCreatedAtDesc(String status);

    List<Notice> findByStatusAndIdIn(String status, List<Long> ids);

    long countByStatus(String status);

    long countByCategory(String category);

    List<Notice> findTop5ByStatusOrderByViewCountDesc(String status);

    List<Notice> findByStatusAndCreatedAtAfter(String status, LocalDateTime time);

    @Query("select n.category, count(n) from Notice n where n.status = :status and n.category is not null group by n.category")
    List<Object[]> countGroupByCategory(@Param("status") String status);

    long countByCreatedAtAfter(LocalDateTime time);
}
