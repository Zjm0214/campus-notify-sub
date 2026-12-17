package com.campus.notify.service;

import com.campus.notify.common.TagWeights;
import com.campus.notify.dto.SubscriptionRequest;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import com.campus.notify.repository.SubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/** 显式订阅配置与匹配 */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    /** 内容相似度按权重放大/缩小的区间, 避免单个标签权重把排序拉爆 */
    private static final double MIN_WEIGHT_FACTOR = 0.5;
    private static final double MAX_WEIGHT_FACTOR = 1.5;

    private final SubscriptionRepository subscriptionRepository;
    private final FilterExpressionMatcher filterMatcher;

    public Subscription get(Long userId) {
        return subscriptionRepository.findByUserId(userId).orElseGet(() -> defaultSubscription(userId));
    }

    private Subscription defaultSubscription(Long userId) {
        return Subscription.builder()
                .userId(userId).tags("").tagWeights("").grades("").majors("").filterExpr("")
                .quietStart("22:00").quietEnd("08:00").emailEnabled(true)
                .build();
    }

    public Subscription save(Long userId, SubscriptionRequest req) {
        Subscription sub = subscriptionRepository.findByUserId(userId).orElseGet(() ->
                Subscription.builder().userId(userId).build());
        sub.setTags(String.join(",", req.getTags()));
        sub.setTagWeights(TagWeights.format(TagWeights.normalize(req.getTags(), req.getTagWeights())));
        sub.setGrades(String.join(",", req.getGrades()));
        sub.setMajors(String.join(",", req.getMajors()));
        sub.setFilterExpr(req.getFilterExpr() == null ? "" : req.getFilterExpr());
        sub.setQuietStart(req.getQuietStart());
        sub.setQuietEnd(req.getQuietEnd());
        sub.setEmailEnabled(req.getEmailEnabled());
        return subscriptionRepository.save(sub);
    }

    /** 当前用户的标签权重 */
    public Map<String, Integer> tagWeights(Long userId) {
        return TagWeights.parse(get(userId).getTagWeights());
    }

    /** 更新标签权重: 只保留用户已选标签, 数值截断到 0-5 */
    public Map<String, Integer> saveTagWeights(Long userId, Map<String, Integer> weights) {
        Subscription sub = subscriptionRepository.findByUserId(userId)
                .orElseGet(() -> defaultSubscription(userId));
        Map<String, Integer> normalized = TagWeights.normalize(
                FilterExpressionMatcher.splitCsv(sub.getTags()), weights);
        sub.setTagWeights(TagWeights.format(normalized));
        subscriptionRepository.save(sub);
        return normalized;
    }

    /** 公告与用户订阅标签的交集权重之和, 未配置权重时按默认 1/标签计 */
    public double weightedInterest(Notice notice, Subscription sub) {
        if (sub == null) {
            return 0;
        }
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        List<String> noticeTags = FilterExpressionMatcher.splitCsv(notice.getTags());
        Map<String, Integer> weights = TagWeights.parse(sub.getTagWeights());
        return subTags.stream()
                .filter(noticeTags::contains)
                .mapToInt(tag -> TagWeights.weightOf(weights, tag))
                .sum();
    }

    /**
     * 加权订阅匹配是否允许生成推送任务:
     * 未设置权重 / 公告未命中订阅标签(如命中筛选表达式) / 未配置标签时保持原行为;
     * 设置了权重时, 命中的标签权重全部为 0 才抑制推送(0 表示不想接收该类信息)。
     */
    public boolean pushAllowed(Notice notice, Subscription sub) {
        if (sub == null) {
            return true;
        }
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        Map<String, Integer> weights = TagWeights.parse(sub.getTagWeights());
        if (subTags.isEmpty() || weights.isEmpty()) {
            return true;
        }
        List<String> noticeTags = FilterExpressionMatcher.splitCsv(notice.getTags());
        List<String> hitTags = subTags.stream().filter(noticeTags::contains).toList();
        if (hitTags.isEmpty()) {
            return true;
        }
        return weightedInterest(notice, sub) > 0;
    }

    /**
     * 用户权重对内容相似度的放大系数:
     * 以该用户已选标签的平均权重为基准, 高于平均放大、低于平均缩小, 系数截断在 [0.5, 1.5];
     * 未配置权重时恒为 1.0(推荐结果与改动前一致), 权重为 0 时返回 0(不再贡献内容相似度)。
     */
    public double contentWeightFactor(Subscription sub, String matchedTag) {
        if (sub == null || matchedTag == null) {
            return 1.0;
        }
        Map<String, Integer> weights = TagWeights.parse(sub.getTagWeights());
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        if (weights.isEmpty() || subTags.isEmpty()) {
            return 1.0;
        }
        int weight = TagWeights.weightOf(weights, matchedTag);
        if (weight <= 0) {
            return 0;
        }
        double average = subTags.stream()
                .mapToInt(tag -> TagWeights.weightOf(weights, tag))
                .average().orElse(TagWeights.DEFAULT);
        if (average <= 0) {
            return 1.0;
        }
        return Math.max(MIN_WEIGHT_FACTOR, Math.min(MAX_WEIGHT_FACTOR, weight / average));
    }

    /** 公告命中用户订阅标签的第一个标签, 未命中返回 null */
    public static String matchedTag(Notice notice, Subscription sub) {
        if (sub == null) {
            return null;
        }
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        return FilterExpressionMatcher.splitCsv(notice.getTags()).stream()
                .filter(subTags::contains)
                .findFirst().orElse(null);
    }

    /**
     * 判断公告是否命中用户订阅:
     * 1. 公告受众(年级/专业)必须覆盖该用户;
     * 2. 命中了自定义筛选表达式则直接通过;
     * 3. 用户勾选了标签时必须命中标签;
     * 4. 用户未限制年级/专业偏好, 或公告未设置限制时视为可推送。
     */
    public boolean match(Notice notice, User user, Subscription sub) {
        if (sub == null) {
            // 没有订阅配置的学生只接收"面向全体"的公告
            return isBlank(notice.getTargetGrades()) && isBlank(notice.getTargetMajors());
        }
        if (!isBlank(notice.getTargetGrades())
                && !FilterExpressionMatcher.splitCsv(notice.getTargetGrades()).contains(user.getGrade())) {
            return false;
        }
        if (!isBlank(notice.getTargetMajors())
                && FilterExpressionMatcher.splitCsv(notice.getTargetMajors()).stream()
                .noneMatch(m -> m.equals(user.getMajor()))) {
            return false;
        }
        // 用户的年级/专业偏好: 与自己的画像不符时不推送
        if (!isBlank(sub.getGrades()) && !FilterExpressionMatcher.splitCsv(sub.getGrades()).contains(user.getGrade())) {
            return false;
        }
        if (!isBlank(sub.getMajors()) && !FilterExpressionMatcher.splitCsv(sub.getMajors()).contains(user.getMajor())) {
            return false;
        }
        boolean filterHit = filterMatcher.matches(sub.getFilterExpr(), notice, sub, user);
        List<String> subTags = FilterExpressionMatcher.splitCsv(sub.getTags());
        List<String> noticeTags = FilterExpressionMatcher.splitCsv(notice.getTags());
        if (filterHit) {
            return true;
        }
        if (!subTags.isEmpty()) {
            return noticeTags.stream().anyMatch(subTags::contains);
        }
        return true;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
