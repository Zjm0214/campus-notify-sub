package com.campus.notify.service;

import com.campus.notify.common.Constants;
import com.campus.notify.common.TagWeights;
import com.campus.notify.dto.NoticeResponse;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import com.campus.notify.entity.UserBehavior;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.SubscriptionRepository;
import com.campus.notify.repository.UserBehaviorRepository;
import com.campus.notify.repository.UserRepository;
import com.campus.notify.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 混合推荐: 内容向量相似度(0.6) + 协同过滤(0.4), 结果附带可解释理由。
 * 行为权重: 点击1 / 阅读1+时长 / 收藏3 / 不感兴趣 -1(直接过滤)。
 * 兴趣标签权重作用在内容相似度一侧: 高权重标签放大、低权重标签缩小, 未配置权重时与改动前一致。
 */
@Service
@RequiredArgsConstructor
public class RecommendService {

    /** 行为矩阵缓存有效期: 新行为写入时由 BehaviorService 主动失效 */
    private static final long MATRIX_TTL_MILLIS = 60_000L;

    private final NoticeRepository noticeRepository;
    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final UserBehaviorRepository behaviorRepository;
    private final EmbeddingService embeddingService;
    private final SubscriptionService subscriptionService;

    private volatile Map<Long, Map<Long, Double>> matrixCache;
    private volatile long matrixCachedAt;

    public List<Map<String, Object>> recommend(int limit) {
        Long userId = SecurityUtils.userId();
        List<Notice> notices = noticeRepository.findByStatusOrderByCreatedAtDesc(Constants.NoticeStatus.APPROVED);
        if (notices.isEmpty()) {
            return List.of();
        }
        User user = userRepository.findById(userId).orElseThrow();
        Subscription sub = subscriptionRepository.findByUserId(userId).orElse(null);
        Map<String, Integer> tagWeights = TagWeights.parse(sub == null ? null : sub.getTagWeights());
        List<UserBehavior> mine = behaviorRepository.findByUserIdOrderByCreatedAtDesc(userId);

        Map<Long, Notice> noticeMap = new HashMap<>();
        notices.forEach(n -> noticeMap.put(n.getId(), n));

        Set<Long> disliked = new HashSet<>();
        Map<Long, Double> myWeights = new HashMap<>();
        double[] profile = new double[EmbeddingService.DIM];
        double weightSum = 0;

        for (UserBehavior b : mine) {
            if (Constants.BehaviorType.DISLIKE.equals(b.getType())) {
                disliked.add(b.getNoticeId());
                continue;
            }
            Notice n = noticeMap.get(b.getNoticeId());
            if (n == null) {
                continue;
            }
            double w = weightOf(b);
            myWeights.merge(n.getId(), w, Double::sum);
            double[] v = embeddingService.noticeVector(n);
            for (int i = 0; i < profile.length; i++) {
                profile[i] += v[i] * w;
            }
            weightSum += w;
        }

        Map<Long, Map<Long, Double>> userMatrix = userMatrix();
        Map<Long, Double> rawCf = computeCf(userId, myWeights, userMatrix, noticeMap);
        double maxCf = rawCf.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Notice n : notices) {
            if (disliked.contains(n.getId())) {
                continue;
            }
            double[] vec = embeddingService.noticeVector(n);
            double content = weightSum > 0 ? Math.max(EmbeddingService.cosine(profile, vec), 0) : 0;
            double cf = maxCf > 0 ? rawCf.getOrDefault(n.getId(), 0.0) / maxCf : 0;
            double popularity = Math.min((n.getViewCount() == null ? 0 : n.getViewCount()) / 100.0, 1.0);
            double tagAffinity = tagAffinity(n, sub);
            // 兴趣标签权重作用在内容相似度一侧: 高于个人平均权重放大, 低于平均缩小
            String matchedTag = SubscriptionService.matchedTag(n, sub);
            double weightedContent = Math.min(1.0,
                    content * subscriptionService.contentWeightFactor(sub, matchedTag));

            double score = weightSum > 0
                    ? 0.6 * weightedContent + 0.4 * cf
                    : 0.45 * tagAffinity + 0.35 * popularity + 0.2 * weightedContent;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("notice", NoticeResponse.from(n));
            item.put("score", round(score));
            item.put("contentScore", round(weightedContent));
            item.put("baseContentScore", round(content));
            item.put("cfScore", round(cf));
            item.put("matchedTag", matchedTag);
            item.put("tagWeight", matchedTag == null ? null : TagWeights.weightOf(tagWeights, matchedTag));
            item.put("reasons", reasons(n, sub, content, cf, tagAffinity, popularity, matchedTag, tagWeights));
            result.add(item);
        }

        result.sort((a, b) -> Double.compare((double) b.get("score"), (double) a.get("score")));
        return result.stream().limit(limit).toList();
    }

    private double weightOf(UserBehavior b) {
        return switch (b.getType()) {
            case Constants.BehaviorType.FAVORITE -> 3.0;
            case Constants.BehaviorType.READ -> 1.0 + Math.min(b.getDurationSeconds() / 60.0, 2.0);
            default -> 1.0;
        };
    }

    /** 行为矩阵: 缓存 TTL 内复用, 避免每次推荐都 findAll 重建整张矩阵 */
    private Map<Long, Map<Long, Double>> userMatrix() {
        long now = System.currentTimeMillis();
        Map<Long, Map<Long, Double>> cached = matrixCache;
        if (cached != null && now - matrixCachedAt < MATRIX_TTL_MILLIS) {
            return cached;
        }
        synchronized (this) {
            cached = matrixCache;
            if (cached != null && System.currentTimeMillis() - matrixCachedAt < MATRIX_TTL_MILLIS) {
                return cached;
            }
            Map<Long, Map<Long, Double>> matrix = buildUserMatrix();
            matrixCache = matrix;
            matrixCachedAt = System.currentTimeMillis();
            return matrix;
        }
    }

    /** 行为写入后调用, 让下一次推荐读取最新矩阵 */
    public void invalidateMatrixCache() {
        matrixCache = null;
    }

    /** user -> (notice -> weight) 的行为矩阵 */
    private Map<Long, Map<Long, Double>> buildUserMatrix() {
        Map<Long, Map<Long, Double>> matrix = new HashMap<>();
        for (UserBehavior b : behaviorRepository.findAll()) {
            if (Constants.BehaviorType.DISLIKE.equals(b.getType())) {
                continue;
            }
            matrix.computeIfAbsent(b.getUserId(), k -> new HashMap<>())
                    .merge(b.getNoticeId(), weightOf(b), Double::sum);
        }
        return matrix;
    }

    /** User-Based CF: 与相似用户的共现加权 */
    private Map<Long, Double> computeCf(Long userId, Map<Long, Double> myWeights,
                                        Map<Long, Map<Long, Double>> matrix, Map<Long, Notice> noticeMap) {
        Map<Long, Double> scores = new HashMap<>();
        if (myWeights.isEmpty()) {
            return scores;
        }
        for (Map.Entry<Long, Map<Long, Double>> entry : matrix.entrySet()) {
            if (entry.getKey().equals(userId)) {
                continue;
            }
            double sim = jaccard(myWeights.keySet(), entry.getValue().keySet());
            if (sim <= 0) {
                continue;
            }
            for (Map.Entry<Long, Double> item : entry.getValue().entrySet()) {
                if (!noticeMap.containsKey(item.getKey()) || myWeights.containsKey(item.getKey())) {
                    continue;
                }
                scores.merge(item.getKey(), sim * item.getValue(), Double::sum);
            }
        }
        return scores;
    }

    private static double jaccard(Set<Long> a, Set<Long> b) {
        Set<Long> inter = new HashSet<>(a);
        inter.retainAll(b);
        Set<Long> union = new HashSet<>(a);
        union.addAll(b);
        return union.isEmpty() ? 0 : (double) inter.size() / union.size();
    }

    private double tagAffinity(Notice n, Subscription sub) {
        if (sub == null) {
            return 0;
        }
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        List<String> noticeTags = FilterExpressionMatcher.splitCsv(n.getTags());
        if (!subTags.isEmpty() && noticeTags.stream().anyMatch(subTags::contains)) {
            return 1.0;
        }
        if (n.getCategory() != null && n.getCategory().equals(n.getAiCategory())) {
            return 0.5;
        }
        return 0.2;
    }

    private List<String> reasons(Notice n, Subscription sub, double content, double cf,
                                 double tagAffinity, double popularity, String matchedTag,
                                 Map<String, Integer> tagWeights) {
        List<String> reasons = new ArrayList<>();
        if (matchedTag != null) {
            int weight = TagWeights.weightOf(tagWeights, matchedTag);
            if (weight > TagWeights.DEFAULT) {
                reasons.add("因为你把「" + matchedTag + "」类权重调高到 " + weight + "，这类信息优先推荐");
            } else if (weight == 0) {
                reasons.add("「" + matchedTag + "」类权重为 0，仅作一般展示");
            } else {
                reasons.add("匹配你订阅的标签「" + matchedTag + "」");
            }
        }
        if (content >= 0.5) {
            reasons.add("内容与你近期阅读兴趣高度相似");
        }
        if (cf > 0.2) {
            reasons.add("相似用户也在关注该公告");
        }
        if (n.getAiImportance() != null && n.getAiImportance() >= 0.7) {
            reasons.add("AI 判定为高重要度通知");
        }
        if (prominence(n)) {
            reasons.add("近期热门公告");
        }
        if (reasons.isEmpty()) {
            reasons.add("根据你的订阅与浏览历史综合推荐");
        }
        return reasons;
    }

    private boolean prominence(Notice n) {
        return n.getViewCount() != null && n.getViewCount() >= 20;
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
