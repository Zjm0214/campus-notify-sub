package com.campus.notify.service;

import com.campus.notify.entity.OperationLog;
import com.campus.notify.repository.OperationLogRepository;
import com.campus.notify.security.LoginUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 操作日志记录。
 * 显式使用 notifyExecutor 提交写库任务: 原来同类内调用 @Async 方法不会经过代理, 实际并未异步。
 */
@Slf4j
@Service
public class OperationLogService {

    private final OperationLogRepository repository;
    private final Executor notifyExecutor;

    public OperationLogService(OperationLogRepository repository,
                               @Qualifier("notifyExecutor") Executor notifyExecutor) {
        this.repository = repository;
        this.notifyExecutor = notifyExecutor;
    }

    /** 非阻塞记录, 失败不影响主流程 */
    public void log(Long userId, String username, String action, String targetType, Long targetId,
                    String detail, String ip) {
        // 在请求线程内取 IP, 异步线程拿不到 RequestContext
        OperationLog entity = OperationLog.builder()
                .userId(userId).username(username).action(action)
                .targetType(targetType).targetId(targetId).detail(detail)
                .ip(ip == null ? clientIp() : ip)
                .build();
        try {
            notifyExecutor.execute(() -> {
                try {
                    repository.save(entity);
                } catch (Exception e) {
                    log.warn("操作日志写入失败: {}", e.getMessage());
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("操作日志队列已满, 已丢弃日志 action={}", action);
        }
    }

    public void log(String action, String targetType, Long targetId, String detail) {
        try {
            LoginUser user = com.campus.notify.security.SecurityUtils.current();
            log(user.getId(), user.getUsername(), action, targetType, targetId, detail, null);
        } catch (Exception ignored) {
            log(null, "SYSTEM", action, targetType, targetId, detail, null);
        }
    }

    public Page<OperationLog> page(int page, int size) {
        return repository.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(page - 1, 0), size));
    }

    private String clientIp() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? "unknown" : attrs.getRequest().getRemoteAddr();
    }
}
