package com.campus.notify.service;

import com.campus.notify.common.TagWeights;
import com.campus.notify.dto.SubscriptionRequest;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.repository.SubscriptionRepository;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 兴趣标签权重: 解析/序列化、加权订阅匹配、内容相似度系数 */
class SubscriptionServiceTagWeightTest {

    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private final SubscriptionService service =
            new SubscriptionService(subscriptionRepository, new FilterExpressionMatcher());

    private Notice notice(String tags) {
        return Notice.builder().id(1L).title("公告").content("内容").tags(tags).build();
    }

    private Subscription sub(String tags, String weights) {
        return Subscription.builder().userId(1L).tags(tags).tagWeights(weights).build();
    }

    @Test
    void parseAndFormatTagWeights() {
        Map<String, Integer> weights = TagWeights.parse("讲座:5, 竞赛:2,坏数据,社团:9,选课:-1");

        assertEquals(5, weights.get("讲座"));
        assertEquals(2, weights.get("竞赛"));
        assertEquals(5, weights.get("社团"), "越界权重截断到上限 5");
        assertEquals(0, weights.get("选课"), "负权重截断到 0");
        assertEquals(4, weights.size(), "非法片段直接忽略");
        assertEquals("讲座:5,竞赛:2,社团:5,选课:0", TagWeights.format(weights));
        assertTrue(TagWeights.parse("").isEmpty());
        assertTrue(TagWeights.format(Map.of()).isEmpty());
    }

    @Test
    void normalizeKeepsOnlySubscribedTags() {
        Map<String, Integer> raw = new LinkedHashMap<>();
        raw.put("讲座", 4);
        raw.put("社团", 5);

        Map<String, Integer> normalized = TagWeights.normalize(List.of("讲座", "竞赛"), raw);

        assertEquals(Map.of("讲座", 4), normalized);
        assertEquals(1, TagWeights.weightOf(normalized, "竞赛"), "未设置的标签按默认 1 计");
    }

    @Test
    void pushAllowedKeepsLegacyBehaviorWithoutWeights() {
        assertTrue(service.pushAllowed(notice("讲座"), sub("讲座", "")));
        assertTrue(service.pushAllowed(notice("讲座"), sub("讲座", null)));
        assertTrue(service.pushAllowed(notice("讲座"), null), "无订阅时保持原行为");
        assertTrue(service.pushAllowed(notice("讲座"), sub("", "讲座:0")));
        assertTrue(service.pushAllowed(notice("讲座"), sub("社团", "社团:0")),
                "公告未命中订阅标签(如走筛选表达式)时不被权重抑制");
    }

    @Test
    void pushAllowedSuppressesOnlyZeroWeightHits() {
        assertFalse(service.pushAllowed(notice("讲座"), sub("讲座,竞赛", "讲座:0,竞赛:2")));
        assertTrue(service.pushAllowed(notice("讲座,竞赛"), sub("讲座,竞赛", "讲座:0,竞赛:2")),
                "命中多个标签时只要有一个权重为正就仍然推送");
        assertTrue(service.pushAllowed(notice("讲座"), sub("讲座", "讲座:5")));
    }

    @Test
    void weightedInterestSumsHitTagWeights() {
        assertEquals(4.0, service.weightedInterest(notice("讲座,竞赛"), sub("讲座,竞赛", "讲座:3")), 1e-9);
        assertEquals(1.0, service.weightedInterest(notice("竞赛"), sub("讲座,竞赛", "")), 1e-9,
                "未设置权重时每个命中标签按 1 计");
        assertEquals(0.0, service.weightedInterest(notice("社团"), sub("讲座", "讲座:5")), 1e-9);
    }

    @Test
    void contentWeightFactorNeutralWithoutWeights() {
        assertEquals(1.0, service.contentWeightFactor(sub("讲座,竞赛", ""), "讲座"), 1e-9);
        assertEquals(1.0, service.contentWeightFactor(sub("讲座", "讲座:3"), null), 1e-9);
        assertEquals(1.0, service.contentWeightFactor(null, "讲座"), 1e-9);
        assertEquals(1.0, service.contentWeightFactor(sub("讲座,竞赛", "讲座:2,竞赛:2"), "讲座"), 1e-9,
                "所有标签权重相同时不改变内容相似度");
    }

    @Test
    void contentWeightFactorBoostsHighWeight() {
        Subscription sub = sub("讲座,竞赛", "讲座:5,竞赛:1");

        assertEquals(1.5, service.contentWeightFactor(sub, "讲座"), 1e-9);
        assertEquals(0.5, service.contentWeightFactor(sub, "竞赛"), 1e-9);
        assertEquals(0.0, service.contentWeightFactor(sub("讲座,竞赛", "讲座:0,竞赛:1"), "讲座"), 1e-9);
    }

    @Test
    void saveTagWeightsKeepsSelectedTagsOnly() {
        when(subscriptionRepository.findByUserId(1L)).thenReturn(Optional.of(sub("讲座,竞赛", "")));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Integer> saved = service.saveTagWeights(1L, Map.of("讲座", 9, "社团", 5));

        assertEquals(Map.of("讲座", 5), saved);
        verify(subscriptionRepository).save(argThat(s -> "讲座:5".equals(s.getTagWeights())));
    }

    @Test
    void saveTagWeightsCreatesSubscriptionWhenAbsent() {
        when(subscriptionRepository.findByUserId(2L)).thenReturn(Optional.empty());
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Integer> saved = service.saveTagWeights(2L, Map.of("讲座", 3));

        assertTrue(saved.isEmpty(), "尚未勾选标签时没有可保存的权重");
        verify(subscriptionRepository).save(argThat(s -> "".equals(s.getTagWeights())));
    }

    @Test
    void saveSubscriptionStoresWeightsOfSelectedTags() {
        when(subscriptionRepository.findByUserId(1L)).thenReturn(Optional.of(sub("", "")));
        when(subscriptionRepository.save(any(Subscription.class))).thenAnswer(inv -> inv.getArgument(0));

        SubscriptionRequest req = new SubscriptionRequest();
        req.setTags(List.of("讲座", "竞赛"));
        req.setTagWeights(Map.of("讲座", 5, "社团", 2));
        req.setEmailEnabled(true);

        Subscription saved = service.save(1L, req);

        assertEquals("讲座,竞赛", saved.getTags());
        assertEquals("讲座:5", saved.getTagWeights(), "未勾选的标签权重不落库");
    }
}
