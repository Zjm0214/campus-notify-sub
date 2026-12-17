package com.campus.notify.service;

import com.campus.notify.repository.FavoriteRepository;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.PushRecordRepository;
import com.campus.notify.repository.PushTaskRepository;
import com.campus.notify.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 大屏 model 段的重要度口径必须从 AI /stats 透传, 离线时使用降级文案 */
class StatsServiceImportanceNatureTest {

    private final NoticeRepository noticeRepository = mock(NoticeRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PushRecordRepository pushRecordRepository = mock(PushRecordRepository.class);
    private final PushTaskRepository pushTaskRepository = mock(PushTaskRepository.class);
    private final FavoriteRepository favoriteRepository = mock(FavoriteRepository.class);
    private final AiClientService aiClientService = mock(AiClientService.class);
    private final CacheService cacheService = mock(CacheService.class);
    private final Executor directExecutor = Runnable::run;

    private StatsService newService() {
        StatsService service = new StatsService(noticeRepository, userRepository, pushRecordRepository,
                pushTaskRepository, favoriteRepository, aiClientService, cacheService,
                new ObjectMapper(), directExecutor);
        ReflectionTestUtils.setField(service, "aiTimeoutMs", 1000L);
        return service;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> modelOf(Map<String, Object> dashboard) {
        return (Map<String, Object>) dashboard.get("model");
    }

    @Test
    void passesThroughImportanceNatureFromAiStats() {
        when(aiClientService.metrics()).thenReturn(Map.of("engine", "TextCNN"));
        when(aiClientService.stats()).thenReturn(Map.of("importanceNature", "规则打分: 6 维可解释特征加权"));
        when(aiClientService.scatter(anyString())).thenReturn(Map.of("points", List.of()));
        when(aiClientService.ablation()).thenReturn(Map.of("items", List.of()));

        Map<String, Object> model = modelOf(newService().dashboard());

        assertEquals("规则打分: 6 维可解释特征加权", model.get("importanceNature"));
        assertEquals(Boolean.TRUE, model.get("online"));
    }

    @Test
    void fallsBackWhenAiStatsUnavailable() {
        when(aiClientService.metrics()).thenReturn(null);
        when(aiClientService.stats()).thenReturn(null);
        when(aiClientService.scatter(anyString())).thenReturn(null);
        when(aiClientService.ablation()).thenReturn(null);

        Map<String, Object> model = modelOf(newService().dashboard());

        assertEquals(StatsService.IMPORTANCE_NATURE_FALLBACK, model.get("importanceNature"));
        assertEquals(Boolean.FALSE, model.get("online"));
    }
}
