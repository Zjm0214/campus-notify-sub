package com.campus.notify.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 缓存服务: 优先 Redis, 不可用时用进程内缓存兜底, 保证无 Redis 环境也能工作。
 * Redis 失败后 60 秒内不再重试, 避免每次请求都等待连接超时。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CacheService {

    private static final int MAX_LOCAL_ENTRIES = 2000;
    private static final long REDIS_RETRY_INTERVAL_MS = 60_000L;
    private static final long LOCAL_FALLBACK_TTL_MS = 30_000L;

    private final StringRedisTemplate redisTemplate;
    private final Map<String, LocalEntry> localCache = new ConcurrentHashMap<>();
    private volatile long redisRetryAt = 0L;

    public void set(String key, String value, long ttlSeconds) {
        localCache.put(key, new LocalEntry(value, System.currentTimeMillis() + ttlSeconds * 1000));
        cleanupIfNeeded();
        if (!redisUsable()) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, value, Duration.ofSeconds(ttlSeconds));
        } catch (Exception e) {
            markRedisFailure();
            log.debug("Redis 写入失败, 已使用本地缓存: {}", e.getMessage());
        }
    }

    public String get(String key) {
        LocalEntry entry = localCache.get(key);
        if (entry != null) {
            if (entry.expiresAt() > System.currentTimeMillis()) {
                return entry.value();
            }
            localCache.remove(key);
        }
        if (!redisUsable()) {
            return null;
        }
        try {
            String value = redisTemplate.opsForValue().get(key);
            if (value != null) {
                localCache.put(key, new LocalEntry(value, System.currentTimeMillis() + LOCAL_FALLBACK_TTL_MS));
            }
            return value;
        } catch (Exception e) {
            markRedisFailure();
            log.debug("Redis 读取失败, 已忽略: {}", e.getMessage());
            return null;
        }
    }

    public void delete(String key) {
        localCache.remove(key);
        if (!redisUsable()) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            markRedisFailure();
        }
    }

    private boolean redisUsable() {
        return System.currentTimeMillis() >= redisRetryAt;
    }

    private void markRedisFailure() {
        redisRetryAt = System.currentTimeMillis() + REDIS_RETRY_INTERVAL_MS;
    }

    private void cleanupIfNeeded() {
        if (localCache.size() <= MAX_LOCAL_ENTRIES) {
            return;
        }
        long now = System.currentTimeMillis();
        localCache.entrySet().removeIf(e -> e.getValue().expiresAt() <= now);
    }

    private record LocalEntry(String value, long expiresAt) {
    }
}
