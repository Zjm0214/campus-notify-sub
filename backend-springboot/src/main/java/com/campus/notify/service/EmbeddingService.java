package com.campus.notify.service;

import com.campus.notify.entity.Notice;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文本向量服务: 优先调用 Python AI 的 64 维语义向量;
 * AI 不可用时使用本地字符 bigram 哈希向量兜底, 保证推荐功能可演示。
 */
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    public static final int DIM = 64;

    private final AiClientService aiClientService;
    private final Map<Long, double[]> noticeCache = new ConcurrentHashMap<>();

    public double[] vector(String text) {
        List<Double> remote = aiClientService.embed(text);
        if (remote != null && remote.size() == DIM) {
            return normalize(remote.stream().mapToDouble(Double::doubleValue).toArray());
        }
        return localVector(text);
    }

    public double[] noticeVector(Notice notice) {
        return noticeCache.computeIfAbsent(notice.getId(),
                id -> vector(notice.getTitle() + " " + notice.getContent()));
    }

    public void evict(Long noticeId) {
        noticeCache.remove(noticeId);
    }

    /** 本地兜底: 字符 + 字符 bigram 哈希到 64 维 */
    public double[] localVector(String text) {
        double[] v = new double[DIM];
        if (text == null) {
            return v;
        }
        String clean = text.replaceAll("[^\\u4e00-\\u9fa5a-zA-Z0-9]", "");
        for (int i = 0; i < clean.length(); i++) {
            int h = Math.floorMod(clean.charAt(i) * 31, DIM);
            v[h] += 0.5;
            if (i < clean.length() - 1) {
                int h2 = Math.floorMod(clean.charAt(i) * 131 + clean.charAt(i + 1), DIM);
                v[h2] += 1.0;
            }
        }
        return normalize(v);
    }

    public static double cosine(double[] a, double[] b) {
        if (a == null || b == null || a.length != b.length) {
            return 0;
        }
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) {
            return 0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    private static double[] normalize(double[] v) {
        double norm = 0;
        for (double x : v) {
            norm += x * x;
        }
        norm = Math.sqrt(norm);
        if (norm == 0) {
            return v;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] /= norm;
        }
        return v;
    }
}
