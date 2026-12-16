package com.campus.notify.scheduler;

import com.campus.notify.service.PushService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时任务:
 * 1. 每 30 秒派发到期推送任务;
 * 2. 每 10 分钟扫描进入 24h 截止窗口的公告并补生成提醒。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PushScheduler {

    private final PushService pushService;

    @Scheduled(fixedDelayString = "${app.push.dispatch-interval-ms:30000}")
    public void dispatch() {
        int count = pushService.dispatchDue();
        if (count > 0) {
            log.info("[定时推送] 本轮发送 {} 条", count);
        }
    }

    @Scheduled(cron = "0 0/10 * * * ?")
    public void scanDeadline() {
        pushService.ensureUpcomingReminders();
    }
}
