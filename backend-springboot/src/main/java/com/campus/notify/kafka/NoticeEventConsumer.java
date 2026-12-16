package com.campus.notify.kafka;

import com.campus.notify.service.PushService;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.service.AiClientService;
import com.campus.notify.entity.Notice;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 公告审核通过事件消费者:
 * AI 解析 -> 更新公告 AI 字段 -> 向量入库 -> 生成推送任务。
 * Kafka 关闭时由 Publisher 直接调用 consume(), 行为保持一致。
 *
 * 注意: 事件由 NoticeService 在事务提交后(afterCommit)才发布, 因此这里读到的一定是已提交的
 * APPROVED 状态; 本方法自身不开启外层事务, AI 字段回写使用独立事务, 不会被审核事务覆盖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NoticeEventConsumer {

    private final NoticeRepository noticeRepository;
    private final AiClientService aiClientService;
    private final PushService pushService;

    @KafkaListener(topics = "${app.kafka.topic:campus-notice-approved}",
            groupId = "${spring.kafka.consumer.group-id:campus-notify-group}")
    public void onMessage(String message) {
        consume(message);
    }

    public void consume(String message) {
        try {
            Long noticeId = Long.valueOf(message.trim());
            Notice notice = noticeRepository.findById(noticeId).orElse(null);
            if (notice == null) {
                return;
            }
            Map<String, Object> ai = aiClientService.predict(notice.getTitle(), notice.getContent());
            if (ai != null) {
                notice.setAiCategory((String) ai.get("category"));
                notice.setSummary((String) ai.get("summary"));
                notice.setTargetAudience((String) ai.get("audience"));
                if (ai.get("confidence") instanceof Number c) {
                    notice.setAiConfidence(c.doubleValue());
                }
                if (ai.get("importance") instanceof Number i) {
                    notice.setAiImportance(i.doubleValue());
                }
                noticeRepository.save(notice);
            }
            aiClientService.indexNotice(notice.getId(), notice.getTitle() + " " + notice.getContent(),
                    notice.getCategory());

            int tasks = pushService.generateForNotice(noticeId);
            log.info("公告 {} 异步处理完成, 生成推送任务 {} 条", noticeId, tasks);
        } catch (Exception e) {
            log.error("公告事件处理失败: {}", message, e);
        }
    }
}
