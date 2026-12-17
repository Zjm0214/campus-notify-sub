package com.campus.notify.service;

import com.campus.notify.common.Constants;
import com.campus.notify.dto.NoticeResponse;
import com.campus.notify.entity.Notice;
import com.campus.notify.entity.Subscription;
import com.campus.notify.entity.User;
import com.campus.notify.entity.UserBehavior;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.SubscriptionRepository;
import com.campus.notify.repository.UserBehaviorRepository;
import com.campus.notify.repository.UserRepository;
import com.campus.notify.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 标签权重在推荐中的作用: 加权内容相似度影响排序并体现在推荐理由中 */
class RecommendServiceTagWeightTest {

    private static final Long USER_ID = 9L;

    private final NoticeRepository noticeRepository = mock(NoticeRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private final UserBehaviorRepository behaviorRepository = mock(UserBehaviorRepository.class);
    private final EmbeddingService embeddingService = mock(EmbeddingService.class);

    private final RecommendService recommendService = new RecommendService(noticeRepository, userRepository,
            subscriptionRepository, behaviorRepository, embeddingService,
            new SubscriptionService(subscriptionRepository, new FilterExpressionMatcher()));

    private final Notice readNotice = notice(100L);
    private final Notice contestNotice = notice(2L);
    private final Notice lectureNotice = notice(1L);

    private Notice notice(Long id) {
        return Notice.builder().id(id).title("人工智能学术报告").content("人工智能 学术 报告")
                .category("讲座活动").aiCategory("讲座活动")
                .tags(id == 2L ? "竞赛" : "讲座")
                .status(Constants.NoticeStatus.APPROVED).urgent(false).viewCount(0).aiImportance(0.5)
                .build();
    }

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new LoginUser(USER_ID, "student", "", Constants.Role.STUDENT, "王小明"),
                        null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(
                User.builder().id(USER_ID).grade("2023").major("计算机科学与技术").build()));
        when(noticeRepository.findByStatusOrderByCreatedAtDesc(Constants.NoticeStatus.APPROVED))
                .thenReturn(List.of(readNotice, contestNotice, lectureNotice));
        UserBehavior behavior = UserBehavior.builder().userId(USER_ID).noticeId(readNotice.getId())
                .type(Constants.BehaviorType.READ).durationSeconds(60).build();
        when(behaviorRepository.findByUserIdOrderByCreatedAtDesc(USER_ID)).thenReturn(List.of(behavior));
        when(behaviorRepository.findAll()).thenReturn(List.of(behavior));
        when(embeddingService.noticeVector(readNotice)).thenReturn(vector(1.0, 0.0));
        when(embeddingService.noticeVector(contestNotice)).thenReturn(vector(0.8, 0.6));
        when(embeddingService.noticeVector(lectureNotice)).thenReturn(vector(0.8, 0.6));
    }

    /** 构造 64 维向量(与 EmbeddingService.DIM 对齐), 仅前两维参与余弦计算 */
    private static double[] vector(double v1, double v2) {
        double[] v = new double[EmbeddingService.DIM];
        v[0] = v1;
        v[1] = v2;
        return v;
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Subscription subscription(String weights) {
        return Subscription.builder().userId(USER_ID).tags("讲座,竞赛")
                .tagWeights(weights).grades("").majors("").build();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> itemOf(List<Map<String, Object>> result, Long noticeId) {
        return result.stream()
                .filter(item -> noticeId.equals(((NoticeResponse) item.get("notice")).id()))
                .findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private List<String> reasonsOf(Map<String, Object> item) {
        return (List<String>) item.get("reasons");
    }

    @Test
    void higherWeightTagScoresHigherAndRanksFirst() {
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(subscription("讲座:5,竞赛:1")));

        List<Map<String, Object>> result = recommendService.recommend(10);
        Map<String, Object> lecture = itemOf(result, 1L);
        Map<String, Object> contest = itemOf(result, 2L);

        assertEquals(1.0, (double) lecture.get("contentScore"), 1e-9, "高权重讲座：内容相似度被放大");
        assertEquals(0.4, (double) contest.get("contentScore"), 1e-9, "低权重竞赛：内容相似度被缩小");
        assertTrue(result.indexOf(lecture) < result.indexOf(contest), "高权重标签的公告应排在前面");
        assertTrue(reasonsOf(lecture).stream()
                        .anyMatch(r -> r.contains("讲座") && r.contains("5")),
                "推荐理由应点明用户调高了该标签权重");
    }

    @Test
    void withoutWeightsOrderingAndScoresStayAsBefore() {
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(subscription("")));

        List<Map<String, Object>> result = recommendService.recommend(10);
        Map<String, Object> lecture = itemOf(result, 1L);
        Map<String, Object> contest = itemOf(result, 2L);

        assertEquals(0.8, (double) lecture.get("contentScore"), 1e-9);
        assertEquals(0.8, (double) contest.get("contentScore"), 1e-9);
        assertEquals(lecture.get("score"), contest.get("score"), "未设置权重时两者的分数保持一致");
        assertTrue(result.indexOf(contest) < result.indexOf(lecture), "同分时保持原顺序(行为与改动前一致)");
    }

    @Test
    void zeroWeightTagLosesContentContribution() {
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(subscription("讲座:0,竞赛:1")));

        List<Map<String, Object>> result = recommendService.recommend(10);
        Map<String, Object> lecture = itemOf(result, 1L);
        Map<String, Object> contest = itemOf(result, 2L);

        assertEquals(0.0, (double) lecture.get("contentScore"), 1e-9, "权重 0 表示该类信息不再贡献内容相似度");
        assertTrue((double) contest.get("contentScore") > 0);
        assertTrue(reasonsOf(lecture).stream().anyMatch(r -> r.contains("仅作一般展示")));
    }
}
