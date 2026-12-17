package com.campus.notify.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/** Python AI 服务客户端: 所有调用失败均返回 null, 由上层降级, 保证主流程不中断 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiClientService {

    private final RestTemplate restTemplate;

    @Value("${app.ai.base-url}")
    private String baseUrl;

    @SuppressWarnings("unchecked")
    private Map<String, Object> post(String path, Object body) {
        try {
            ResponseEntity<Map> resp = restTemplate.postForEntity(baseUrl + path, body, Map.class);
            return resp.getBody();
        } catch (Exception e) {
            log.warn("调用 AI 服务失败 {}: {}", path, e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> get(String path) {
        try {
            return restTemplate.getForObject(baseUrl + path, Map.class);
        } catch (Exception e) {
            log.warn("调用 AI 服务失败 {}: {}", path, e.getMessage());
            return null;
        }
    }

    public Map<String, Object> predict(String title, String content) {
        return post("/predict", Map.of("title", title == null ? "" : title,
                "content", content == null ? "" : content));
    }

    public List<Double> embed(String text) {
        Map<String, Object> r = post("/embed", Map.of("text", text == null ? "" : text));
        if (r == null) {
            return null;
        }
        Object v = r.get("vector");
        if (v instanceof List<?> list) {
            return list.stream().map(o -> ((Number) o).doubleValue()).toList();
        }
        return null;
    }

    public void indexNotice(Long noticeId, String text, String label) {
        post("/index", Map.of("noticeId", noticeId, "text", text == null ? "" : text,
                "label", label == null ? "" : label));
    }

    public Map<String, Object> search(String query, int topK) {
        return post("/search", Map.of("query", query, "topK", topK));
    }

    public Map<String, Object> duplicate(String text, Long noticeId) {
        return post("/duplicate", Map.of("text", text == null ? "" : text,
                "noticeId", noticeId == null ? 0 : noticeId));
    }

    public Map<String, Object> metrics() {
        return get("/metrics");
    }

    /** AI 服务统计信息: 含 importanceNature(重要度打分口径) */
    public Map<String, Object> stats() {
        return get("/stats");
    }

    public Map<String, Object> scatter(String method) {
        return get("/scatter?method=" + method);
    }

    public Map<String, Object> ablation() {
        return get("/ablation");
    }

    public boolean healthy() {
        Map<String, Object> r = get("/health");
        return r != null && "UP".equals(r.get("status"));
    }
}
