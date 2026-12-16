package com.campus.notify.service;

import com.campus.notify.common.BusinessException;
import com.campus.notify.common.Constants;
import com.campus.notify.dto.NoticeRequest;
import com.campus.notify.dto.NoticeResponse;
import com.campus.notify.dto.NoticeVersionResponse;
import com.campus.notify.entity.Favorite;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.NoticeVersion;
import com.campus.notify.entity.User;
import com.campus.notify.kafka.NoticeEventPublisher;
import com.campus.notify.repository.*;
import com.campus.notify.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** 公告核心业务: 创建、版本留存、审核、收藏、语义搜索、AI 解析 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final DateTimeFormatter AI_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int FULLTEXT_MIN_KEYWORD_LENGTH = 2;

    private final NoticeRepository noticeRepository;
    private final NoticeVersionRepository versionRepository;
    private final FavoriteRepository favoriteRepository;
    private final UserRepository userRepository;
    private final AiClientService aiClientService;
    private final EmbeddingService embeddingService;
    private final NoticeEventPublisher eventPublisher;
    private final OperationLogService logService;
    private final DataSource dataSource;

    @Value("${app.search.fulltext-enabled:true}")
    private boolean fulltextEnabled;

    /** 数据库是否支持 MySQL 全文检索(首次调用时探测, 失败后永久降级) */
    private volatile Boolean fulltextSupported;

    // ------------------------------------------------------------ 查询
    public Page<Notice> page(int pageNo, int size, String status, String category, String keyword) {
        String role = SecurityUtils.current().getRole();
        Long publisherId = Constants.Role.PUBLISHER.equals(role) ? SecurityUtils.userId() : null;
        String statusFilter = Constants.Role.STUDENT.equals(role)
                ? Constants.NoticeStatus.APPROVED : blankToNull(status);
        Pageable pageable = PageRequest.of(Math.max(pageNo - 1, 0), size);
        String kw = blankToNull(keyword);
        if (kw != null && kw.length() >= FULLTEXT_MIN_KEYWORD_LENGTH && fulltextEnabled && fulltextSupported()) {
            try {
                return noticeRepository.searchFulltext(statusFilter, blankToNull(category), publisherId, kw, pageable);
            } catch (Exception e) {
                fulltextSupported = false;
                log.warn("全文索引不可用, 关键词检索降级为 LIKE: {}", e.getMessage());
            }
        }
        return noticeRepository.search(statusFilter, blankToNull(category), publisherId, kw, pageable);
    }

    public List<Notice> pending() {
        return noticeRepository.findByStatusOrderByCreatedAtDesc(Constants.NoticeStatus.PENDING);
    }

    @Transactional
    public Map<String, Object> detail(Long id) {
        checkReadable(get(id));
        // 原子自增, 避免读改写导致并发丢更新; clearAutomatically 后重新读取最新值
        noticeRepository.incrementViewCount(id);
        Notice notice = get(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("notice", NoticeResponse.from(notice));
        data.put("favorite", favoriteRepository.existsByUserIdAndNoticeId(SecurityUtils.userId(), id));
        data.put("versions", versionRepository.findByNoticeIdOrderByVersionNoDesc(id).stream()
                .map(NoticeVersionResponse::from).toList());
        return data;
    }

    public Notice get(Long id) {
        return noticeRepository.findById(id).orElseThrow(() -> new BusinessException(404, "公告不存在"));
    }

    public List<NoticeVersion> versions(Long id) {
        checkReadable(get(id));
        return versionRepository.findByNoticeIdOrderByVersionNoDesc(id);
    }

    // ------------------------------------------------------------ 写操作
    @Transactional
    public Notice create(NoticeRequest req) {
        Notice notice = Notice.builder()
                .title(req.getTitle())
                .content(req.getContent())
                .category(req.getCategory())
                .tags(join(req.getTags()))
                .targetGrades(join(req.getTargetGrades()))
                .targetMajors(join(req.getTargetMajors()))
                .status(Constants.NoticeStatus.DRAFT)
                .publisherId(SecurityUtils.userId())
                .urgent(Boolean.TRUE.equals(req.getUrgent()))
                .deadline(req.getDeadline())
                .viewCount(0)
                .build();
        applyAi(notice);
        notice = noticeRepository.save(notice);
        saveVersion(notice, SecurityUtils.userId(), "创建公告");
        logService.log("CREATE_NOTICE", "NOTICE", notice.getId(), notice.getTitle());
        return notice;
    }

    @Transactional
    public Notice update(Long id, NoticeRequest req) {
        Notice notice = get(id);
        checkOwner(notice);
        if (!Constants.NoticeStatus.DRAFT.equals(notice.getStatus())
                && !Constants.NoticeStatus.REJECTED.equals(notice.getStatus())) {
            throw new BusinessException("审核中或已发布的公告不可直接修改, 请先撤回");
        }
        notice.setTitle(req.getTitle());
        notice.setContent(req.getContent());
        notice.setCategory(req.getCategory());
        notice.setTags(join(req.getTags()));
        notice.setTargetGrades(join(req.getTargetGrades()));
        notice.setTargetMajors(join(req.getTargetMajors()));
        notice.setDeadline(req.getDeadline());
        notice.setUrgent(Boolean.TRUE.equals(req.getUrgent()));
        applyAi(notice);
        notice = noticeRepository.save(notice);
        embeddingService.evict(id);
        saveVersion(notice, SecurityUtils.userId(), req.getChangeNote() == null ? "编辑公告" : req.getChangeNote());
        logService.log("UPDATE_NOTICE", "NOTICE", id, notice.getTitle());
        return notice;
    }

    @Transactional
    public Notice submit(Long id) {
        Notice notice = get(id);
        checkOwner(notice);
        if (!Constants.NoticeStatus.DRAFT.equals(notice.getStatus())
                && !Constants.NoticeStatus.REJECTED.equals(notice.getStatus())) {
            throw new BusinessException("当前状态不可提交审核");
        }
        notice.setStatus(Constants.NoticeStatus.PENDING);
        notice.setRejectReason(null);
        noticeRepository.save(notice);
        logService.log("SUBMIT_NOTICE", "NOTICE", id, notice.getTitle());
        return notice;
    }

    /** 撤回: 审核中或已发布的公告回到草稿, 供发布员再次编辑 */
    @Transactional
    public Notice withdraw(Long id) {
        Notice notice = get(id);
        checkOwner(notice);
        if (!Constants.NoticeStatus.PENDING.equals(notice.getStatus())
                && !Constants.NoticeStatus.APPROVED.equals(notice.getStatus())) {
            throw new BusinessException("只有审核中或已发布的公告可以撤回");
        }
        notice.setStatus(Constants.NoticeStatus.DRAFT);
        notice.setApprovedAt(null);
        notice.setRejectReason(null);
        noticeRepository.save(notice);
        saveVersion(notice, SecurityUtils.userId(), "撤回公告");
        logService.log("WITHDRAW_NOTICE", "NOTICE", id, notice.getTitle());
        return notice;
    }

    @Transactional
    public Notice approve(Long id, String comment) {
        Notice notice = get(id);
        if (!Constants.NoticeStatus.PENDING.equals(notice.getStatus())) {
            throw new BusinessException("只有待审核公告可以审核通过");
        }
        notice.setStatus(Constants.NoticeStatus.APPROVED);
        notice.setApprovedAt(LocalDateTime.now());
        notice.setRejectReason(null);
        noticeRepository.save(notice);
        saveVersion(notice, SecurityUtils.userId(), "审核通过: " + (comment == null ? "" : comment));
        logService.log("APPROVE_NOTICE", "NOTICE", id, notice.getTitle());
        // 审核通过 -> 事务提交后再发布事件, 避免消费线程读到未提交的 PENDING 状态
        publishAfterCommit(id);
        return notice;
    }

    @Transactional
    public Notice reject(Long id, String reason) {
        Notice notice = get(id);
        if (!Constants.NoticeStatus.PENDING.equals(notice.getStatus())) {
            throw new BusinessException("只有待审核公告可以驳回");
        }
        notice.setStatus(Constants.NoticeStatus.REJECTED);
        notice.setRejectReason(reason);
        noticeRepository.save(notice);
        logService.log("REJECT_NOTICE", "NOTICE", id, reason);
        return notice;
    }

    // ------------------------------------------------------------ 收藏
    @Transactional
    public boolean toggleFavorite(Long noticeId) {
        Long userId = SecurityUtils.userId();
        Notice notice = noticeRepository.findById(noticeId)
                .orElseThrow(() -> new BusinessException(404, "公告不存在"));
        Optional<Favorite> existing = favoriteRepository.findByUserIdAndNoticeId(userId, noticeId);
        if (existing.isPresent()) {
            favoriteRepository.delete(existing.get());
            return false;
        }
        if (!Constants.NoticeStatus.APPROVED.equals(notice.getStatus())) {
            throw new BusinessException("只能收藏已发布的公告");
        }
        favoriteRepository.save(Favorite.builder().userId(userId).noticeId(noticeId).build());
        return true;
    }

    public List<Notice> favorites() {
        List<Long> ids = favoriteRepository.findByUserIdOrderByCreatedAtDesc(SecurityUtils.userId())
                .stream().map(Favorite::getNoticeId).toList();
        return ids.isEmpty() ? List.of() : noticeRepository.findAllById(ids);
    }

    // ------------------------------------------------------------ 语义搜索
    public List<Notice> semanticSearch(String query, int limit) {
        Map<String, Object> r = aiClientService.search(query, limit);
        if (r != null && r.get("results") instanceof List<?> list && !list.isEmpty()) {
            List<Long> ids = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && m.get("id") instanceof Number num && num.longValue() > 0) {
                    ids.add(num.longValue());
                }
            }
            if (!ids.isEmpty()) {
                Map<Long, Notice> map = new HashMap<>();
                noticeRepository.findByStatusAndIdIn(Constants.NoticeStatus.APPROVED, ids)
                        .forEach(n -> map.put(n.getId(), n));
                List<Notice> ordered = new ArrayList<>();
                ids.forEach(i -> {
                    if (map.containsKey(i)) {
                        ordered.add(map.get(i));
                    }
                });
                if (!ordered.isEmpty()) {
                    return ordered;
                }
            }
        }
        // 降级: 数据库模糊匹配
        return noticeRepository.search(Constants.NoticeStatus.APPROVED, null, null, query,
                PageRequest.of(0, limit)).getContent();
    }

    public Map<String, Object> duplicateCheck(String title, String content, Long excludeId) {
        Map<String, Object> r = aiClientService.duplicate(title + " " + content, excludeId);
        if (r != null) {
            return r;
        }
        List<Notice> sameTitle = noticeRepository.search(null, null, null, title,
                PageRequest.of(0, 3)).getContent();
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("isDuplicate", !sameTitle.isEmpty());
        fallback.put("score", sameTitle.isEmpty() ? 0.0 : 1.0);
        fallback.put("similarId", sameTitle.isEmpty() ? null : sameTitle.get(0).getId());
        return fallback;
    }

    // ------------------------------------------------------------ 内部
    public void applyAi(Notice notice) {
        Map<String, Object> ai = aiClientService.predict(notice.getTitle(), notice.getContent());
        if (ai == null) {
            if (notice.getSummary() == null) {
                String content = notice.getContent();
                notice.setSummary(content.length() > 100 ? content.substring(0, 100) + "..." : content);
            }
            if (notice.getAiImportance() == null) {
                notice.setAiImportance(Boolean.TRUE.equals(notice.getUrgent()) ? 0.9 : 0.35);
            }
            return;
        }
        notice.setAiCategory((String) ai.get("category"));
        notice.setAiConfidence(toDouble(ai.get("confidence")));
        notice.setAiImportance(toDouble(ai.get("importance")));
        notice.setSummary((String) ai.get("summary"));
        notice.setTargetAudience((String) ai.get("audience"));
        if (notice.getCategory() == null || notice.getCategory().isBlank()) {
            notice.setCategory((String) ai.get("category"));
        }
        if (notice.getDeadline() == null && ai.get("deadline") != null) {
            try {
                notice.setDeadline(LocalDateTime.parse((String) ai.get("deadline"), AI_FMT));
            } catch (Exception e) {
                log.warn("AI 截止时间解析失败: {}", ai.get("deadline"));
            }
        }
    }

    private void publishAfterCommit(Long noticeId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eventPublisher.publish(noticeId);
                }
            });
        } else {
            eventPublisher.publish(noticeId);
        }
    }

    private boolean fulltextSupported() {
        Boolean supported = fulltextSupported;
        if (supported == null) {
            supported = detectFulltextSupport();
            fulltextSupported = supported;
        }
        return supported;
    }

    private boolean detectFulltextSupport() {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(Locale.ROOT).contains("mysql");
        } catch (SQLException e) {
            log.warn("无法识别数据库类型, 关键词检索使用 LIKE: {}", e.getMessage());
            return false;
        }
    }

    private void saveVersion(Notice notice, Long editorId, String note) {
        long count = versionRepository.countByNoticeId(notice.getId());
        versionRepository.save(NoticeVersion.builder()
                .noticeId(notice.getId())
                .versionNo((int) count + 1)
                .title(notice.getTitle())
                .content(notice.getContent())
                .editorId(editorId)
                .changeNote(note)
                .build());
    }

    private void checkOwner(Notice notice) {
        if (SecurityUtils.isAdmin()) {
            return;
        }
        if (!Objects.equals(notice.getPublisherId(), SecurityUtils.userId())) {
            throw new BusinessException(403, "只能操作自己发布的公告");
        }
    }

    /** 详情读取权限: 管理员不限; 已发布公告所有人可见; 其余仅发布者本人可见 */
    private void checkReadable(Notice notice) {
        if (SecurityUtils.isAdmin()) {
            return;
        }
        if (Constants.NoticeStatus.APPROVED.equals(notice.getStatus())) {
            return;
        }
        if (Constants.Role.PUBLISHER.equals(SecurityUtils.current().getRole())
                && Objects.equals(notice.getPublisherId(), SecurityUtils.userId())) {
            return;
        }
        throw new BusinessException(403, "无权查看该公告");
    }

    private static String join(List<String> list) {
        return list == null ? "" : String.join(",", list.stream().filter(s -> s != null && !s.isBlank()).toList());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static Double toDouble(Object o) {
        return o instanceof Number n ? n.doubleValue() : null;
    }

    public List<User> publishers() {
        return userRepository.findAll().stream()
                .filter(u -> Constants.Role.PUBLISHER.equals(u.getRole())).toList();
    }
}
