package com.campus.notify.service;

import com.campus.notify.common.Constants;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.PushRecord;
import com.campus.notify.repository.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** 大屏统计: 业务数据由 MySQL 聚合, 模型指标/降维坐标由 Python AI 服务提前计算。 */
@Slf4j
@Service
public class StatsService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MM-dd");
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String DASHBOARD_CACHE_KEY = "campus:stats:dashboard";
    private static final long DASHBOARD_CACHE_SECONDS = 90L;
    /** AI 离线时的重要度口径说明, 避免前端显示"未提供" */
    static final String IMPORTANCE_NATURE_FALLBACK = "AI 服务离线, 重要度为本地规则估值(未使用模型)";

    private final NoticeRepository noticeRepository;
    private final UserRepository userRepository;
    private final PushRecordRepository pushRecordRepository;
    private final PushTaskRepository pushTaskRepository;
    private final FavoriteRepository favoriteRepository;
    private final AiClientService aiClientService;
    private final CacheService cacheService;
    private final ObjectMapper objectMapper;
    private final Executor notifyExecutor;

    /** 大屏 AI 调用等待上限, 超时按不可用降级 */
    @Value("${app.stats.ai-timeout-ms:3000}")
    private long aiTimeoutMs;

    public StatsService(NoticeRepository noticeRepository,
                        UserRepository userRepository,
                        PushRecordRepository pushRecordRepository,
                        PushTaskRepository pushTaskRepository,
                        FavoriteRepository favoriteRepository,
                        AiClientService aiClientService,
                        CacheService cacheService,
                        ObjectMapper objectMapper,
                        @Qualifier("notifyExecutor") Executor notifyExecutor) {
        this.noticeRepository = noticeRepository;
        this.userRepository = userRepository;
        this.pushRecordRepository = pushRecordRepository;
        this.pushTaskRepository = pushTaskRepository;
        this.favoriteRepository = favoriteRepository;
        this.aiClientService = aiClientService;
        this.cacheService = cacheService;
        this.objectMapper = objectMapper;
        this.notifyExecutor = notifyExecutor;
    }

    /** 服务端聚合缓存 90 秒(Redis 优先, 不可用时本地缓存兜底), 避免前端轮询反复打 AI */
    public Map<String, Object> dashboard() {
        String cached = cacheService.get(DASHBOARD_CACHE_KEY);
        if (cached != null) {
            try {
                return objectMapper.readValue(cached, new TypeReference<Map<String, Object>>() {
                });
            } catch (Exception e) {
                log.warn("大屏缓存反序列化失败, 重新计算: {}", e.getMessage());
            }
        }
        Map<String, Object> data = buildDashboard();
        try {
            cacheService.set(DASHBOARD_CACHE_KEY, objectMapper.writeValueAsString(data), DASHBOARD_CACHE_SECONDS);
        } catch (Exception e) {
            log.warn("大屏缓存写入失败: {}", e.getMessage());
        }
        return data;
    }

    private Map<String, Object> buildDashboard() {
        List<Notice> approved = noticeRepository.findByStatusOrderByCreatedAtDesc(Constants.NoticeStatus.APPROVED);
        Map<String, Object> model = modelSection();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("overview", overview(approved, Boolean.TRUE.equals(model.get("online"))));
        data.put("categoryDist", categoryDist());
        data.put("noticeTrend", noticeTrend(approved));
        data.put("pushTrend", pushTrend());
        data.put("topTags", topTags(approved));
        data.put("hotNotices", approved.stream()
                .sorted(Comparator.comparing(n -> n.getViewCount() == null ? 0 : n.getViewCount(),
                        Comparator.reverseOrder()))
                .limit(5)
                .map(n -> Map.of("id", n.getId(), "title", n.getTitle(),
                        "category", n.getCategory() == null ? "" : n.getCategory(),
                        "viewCount", n.getViewCount() == null ? 0 : n.getViewCount()))
                .toList());
        data.put("model", model);
        data.put("generatedAt", LocalDateTime.now().format(DATETIME));
        return data;
    }

    private Map<String, Object> overview(List<Notice> approved, boolean aiOnline) {
        long totalRecords = pushRecordRepository.count();
        long success = pushRecordRepository.countBySuccess(true);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalNotices", noticeRepository.count());
        m.put("approvedNotices", approved.size());
        m.put("pendingNotices", noticeRepository.countByStatus(Constants.NoticeStatus.PENDING));
        m.put("students", userRepository.countByRole(Constants.Role.STUDENT));
        m.put("pushTotal", totalRecords);
        m.put("pushSuccessRate", totalRecords == 0 ? 0 : Math.round(success * 10000.0 / totalRecords) / 100.0);
        m.put("pendingTasks", pushTaskRepository.countByStatus(Constants.TaskStatus.PENDING));
        m.put("favorites", favoriteRepository.count());
        m.put("aiOnline", aiOnline);
        return m;
    }

    private List<Map<String, Object>> categoryDist() {
        return noticeRepository.countGroupByCategory(Constants.NoticeStatus.APPROVED).stream()
                .map(row -> Map.<String, Object>of("name", row[0] == null ? "未分类" : row[0],
                        "value", ((Number) row[1]).longValue()))
                .toList();
    }

    private List<Map<String, Object>> noticeTrend(List<Notice> approved) {
        LocalDate start = LocalDate.now().minusDays(6);
        Map<String, Long> counts = approved.stream()
                .filter(n -> n.getCreatedAt() != null && !n.getCreatedAt().toLocalDate().isBefore(start))
                .collect(Collectors.groupingBy(n -> n.getCreatedAt().format(DAY), Collectors.counting()));
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            String day = LocalDate.now().minusDays(i).format(DAY);
            list.add(Map.of("date", day, "count", counts.getOrDefault(day, 0L)));
        }
        return list;
    }

    private List<Map<String, Object>> pushTrend() {
        LocalDateTime start = LocalDate.now().minusDays(6).atStartOfDay();
        List<PushRecord> records = pushRecordRepository.findBySentAtAfter(start);
        Map<String, long[]> map = new HashMap<>();
        for (PushRecord r : records) {
            String day = r.getSentAt() == null ? LocalDate.now().format(DAY) : r.getSentAt().format(DAY);
            long[] arr = map.computeIfAbsent(day, k -> new long[2]);
            if (Boolean.TRUE.equals(r.getSuccess())) {
                arr[0]++;
            } else {
                arr[1]++;
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            String day = LocalDate.now().minusDays(i).format(DAY);
            long[] arr = map.getOrDefault(day, new long[2]);
            list.add(Map.of("date", day, "success", arr[0], "fail", arr[1]));
        }
        return list;
    }

    private List<Map<String, Object>> topTags(List<Notice> approved) {
        Map<String, Long> counter = new HashMap<>();
        for (Notice n : approved) {
            FilterExpressionMatcher.splitCsv(n.getTags()).forEach(t -> counter.merge(t, 1L, Long::sum));
        }
        return counter.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(8)
                .map(e -> Map.<String, Object>of("name", e.getKey(), "value", e.getValue()))
                .toList();
    }

    /**
     * 模型指标 + PCA/LDA 散点 + 消融实验 + 重要度口径:
     * 5 个 AI 请求并行发出并统一设置短超时, AI 不可用时返回 online=false 的降级结构。
     */
    private Map<String, Object> modelSection() {
        CompletableFuture<Map<String, Object>> metricsFuture = async(aiClientService::metrics);
        CompletableFuture<Map<String, Object>> statsFuture = async(aiClientService::stats);
        CompletableFuture<Map<String, Object>> pcaFuture = async(() -> aiClientService.scatter("pca"));
        CompletableFuture<Map<String, Object>> ldaFuture = async(() -> aiClientService.scatter("lda"));
        CompletableFuture<Map<String, Object>> ablationFuture = async(aiClientService::ablation);

        Map<String, Object> metrics = join(metricsFuture);
        Map<String, Object> stats = join(statsFuture);
        Map<String, Object> pca = join(pcaFuture);
        Map<String, Object> lda = join(ldaFuture);
        Map<String, Object> ablation = join(ablationFuture);

        Map<String, Object> section = new LinkedHashMap<>();
        section.put("online", metrics != null);
        section.put("metrics", metrics != null ? metrics : emptyMetrics());
        // models/metrics.json 不含该字段, 从 AI /stats 的 importanceNature 透传
        section.put("importanceNature", importanceNature(stats));
        section.put("scatterPca", pca != null ? pca.get("points") : List.of());
        section.put("scatterLda", lda != null ? lda.get("points") : List.of());
        section.put("ablation", ablation != null ? ablation.get("items") : List.of());
        return section;
    }

    private static String importanceNature(Map<String, Object> stats) {
        if (stats != null && stats.get("importanceNature") instanceof String nature && !nature.isBlank()) {
            return nature;
        }
        return IMPORTANCE_NATURE_FALLBACK;
    }

    private <T> CompletableFuture<T> async(Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, notifyExecutor)
                .orTimeout(aiTimeoutMs, TimeUnit.MILLISECONDS)
                .exceptionally(e -> null);
    }

    private static <T> T join(CompletableFuture<T> future) {
        try {
            return future.get();
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> emptyMetrics() {
        List<String> labels = List.of("教务通知", "讲座活动", "奖助学金", "就业实习", "校园安全", "生活服务");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("engine", "AI 服务未启动");
        m.put("accuracy", 0);
        m.put("precision", 0);
        m.put("recall", 0);
        m.put("f1", 0);
        m.put("labels", labels);
        m.put("confusionMatrix", new int[labels.size()][labels.size()]);
        m.put("prCurve", List.of());
        return m;
    }
}
