package com.campus.notify.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流: 同一账号 + IP 连续失败达到阈值后锁定一段时间,
 * 内存实现, 单实例部署足够; 多实例可替换为 Redis。
 */
@Slf4j
@Component
public class LoginAttemptService {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final int maxFailures;
    private final Duration lockDuration;
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    public LoginAttemptService(@Value("${app.security.login-max-failures:5}") int maxFailures,
                               @Value("${app.security.login-lock-minutes:10}") long lockMinutes) {
        this.maxFailures = Math.max(1, maxFailures);
        this.lockDuration = Duration.ofMinutes(Math.max(1, lockMinutes));
    }

    public boolean isLocked(String key) {
        Attempt attempt = attempts.get(normalize(key));
        return attempt != null && attempt.lockUntil() != null && attempt.lockUntil().isAfter(Instant.now());
    }

    public long remainingLockSeconds(String key) {
        Attempt attempt = attempts.get(normalize(key));
        if (attempt == null || attempt.lockUntil() == null) {
            return 0;
        }
        return Math.max(0, Duration.between(Instant.now(), attempt.lockUntil()).getSeconds());
    }

    public void recordFailure(String key) {
        String normalized = normalize(key);
        Instant now = Instant.now();
        Attempt updated = attempts.compute(normalized, (ignored, current) -> {
            boolean expired = current != null && current.lockUntil() != null
                    && !current.lockUntil().isAfter(now);
            int failures = (current == null || expired) ? 0 : current.failures();
            failures++;
            Instant lockUntil = failures >= maxFailures ? now.plus(lockDuration) : null;
            return new Attempt(failures, lockUntil);
        });
        if (updated != null && updated.lockUntil() != null) {
            log.warn("账号 {} 连续登录失败 {} 次, 已锁定至 {}", normalized, updated.failures(), updated.lockUntil());
        }
        cleanupIfNeeded();
    }

    public void reset(String key) {
        attempts.remove(normalize(key));
    }

    private static String normalize(String key) {
        return key == null ? "" : key.toLowerCase(Locale.ROOT);
    }

    private void cleanupIfNeeded() {
        if (attempts.size() <= CLEANUP_THRESHOLD) {
            return;
        }
        Instant now = Instant.now();
        attempts.entrySet().removeIf(e -> e.getValue().lockUntil() == null
                || !e.getValue().lockUntil().isAfter(now));
    }

    private record Attempt(int failures, Instant lockUntil) {
    }
}
