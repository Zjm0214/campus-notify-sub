package com.campus.notify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.PushTaskRepository;
import com.campus.notify.repository.UserRepository;
import com.campus.notify.service.NoticeService;
import com.campus.notify.service.RecommendService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 集成冒烟测试(H2 内存库):
 * 容器启动 / 演示数据 / 登录鉴权 / 公告列表 / 推荐 / 大屏 / 角色越权。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CampusNotifyApplicationTests {

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NoticeRepository noticeRepository;
    @Autowired
    private PushTaskRepository pushTaskRepository;
    @Autowired
    private NoticeService noticeService;
    @Autowired
    private RecommendService recommendService;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        return node.path("data").path("token").asText();
    }

    @Test
    void contextLoadsAndSeedsData() {
        assertNotNull(noticeService);
        assertNotNull(recommendService);
        assertEquals(5, userRepository.count());
        assertTrue(noticeRepository.countByStatus("APPROVED") >= 8);
        assertTrue(noticeRepository.countByStatus("PENDING") >= 1);
    }

    @Test
    void studentCanLoginAndBrowse() throws Exception {
        String token = login("student");
        MvcResult result = mockMvc.perform(get("/api/notices").header("Authorization", "Bearer " + token)
                        .param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.list").isArray())
                .andReturn();
        JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
        assertTrue(node.path("data").path("total").asLong() >= 8);
    }

    @Test
    void recommendAndDashboardAvailable() throws Exception {
        String token = login("student");
        mockMvc.perform(get("/api/recommend").header("Authorization", "Bearer " + token).param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reasons").isArray());

        mockMvc.perform(get("/api/stats/dashboard").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overview").exists())
                .andExpect(jsonPath("$.data.categoryDist").isArray())
                .andExpect(jsonPath("$.data.model").exists())
                // 重要度口径必须透传, AI 离线时返回降级说明而不是空值
                .andExpect(jsonPath("$.data.model.importanceNature").isNotEmpty());
    }

    @Test
    void adminCanApprovePendingNotice() throws Exception {
        String token = login("admin");
        // 选一条有学生订阅命中的待审公告(标签含"奖学金"), 保证能生成推送任务
        Long pendingId = noticeRepository.findByStatusOrderByCreatedAtDesc("PENDING").stream()
                .filter(n -> n.getTags() != null && n.getTags().contains("奖学金"))
                .findFirst().orElseThrow().getId();
        mockMvc.perform(post("/api/notices/" + pendingId + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"集成测试通过\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        // P0 回归: 事件必须在事务提交后发布, 异步消费线程才能读到 APPROVED 并生成推送任务
        long tasks = 0;
        for (int i = 0; i < 50 && tasks == 0; i++) {
            Thread.sleep(100);
            tasks = pushTaskRepository.countByNoticeId(pendingId);
        }
        assertTrue(tasks > 0, "审核通过后应生成推送任务, 实际为 0(事务竞态回归)");
    }

    @Test
    void studentCannotAccessAdminApis() throws Exception {
        String token = login("student");
        mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousRequestRejected() throws Exception {
        mockMvc.perform(get("/api/notices")).andExpect(status().isUnauthorized());
    }
}
