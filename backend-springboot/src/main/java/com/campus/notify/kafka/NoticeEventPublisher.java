package com.campus.notify.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 公告事件发布器。
 * app.kafka.enabled=true  -> 投递到 Kafka Topic, 异步解耦;
 * app.kafka.enabled=false -> 本地线程池(notifyExecutor)直接消费, 无需安装 Kafka 即可跑通全流程。
 */
@Slf4j
@Component
public class NoticeEventPublisher {

    private final NoticeEventConsumer consumer;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Executor notifyExecutor;

    @Value("${app.kafka.enabled:false}")
    private boolean kafkaEnabled;

    @Value("${app.kafka.topic:campus-notice-approved}")
    private String topic;

    public NoticeEventPublisher(NoticeEventConsumer consumer,
                                KafkaTemplate<String, String> kafkaTemplate,
                                @Qualifier("notifyExecutor") Executor notifyExecutor) {
        this.consumer = consumer;
        this.kafkaTemplate = kafkaTemplate;
        this.notifyExecutor = notifyExecutor;
    }

    public void publish(Long noticeId) {
        String payload = String.valueOf(noticeId);
        if (kafkaEnabled) {
            kafkaTemplate.send(topic, payload)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Kafka 投递失败, 降级本地处理: {}", ex.getMessage());
                            localConsume(payload);
                        } else {
                            log.info("公告 {} 已投递 Kafka topic={}", noticeId, topic);
                        }
                    });
        } else {
            localConsume(payload);
        }
    }

    private void localConsume(String payload) {
        try {
            notifyExecutor.execute(() -> consumer.consume(payload));
        } catch (RejectedExecutionException e) {
            log.error("本地异步队列已满, 改为同步处理公告事件 {}", payload);
            consumer.consume(payload);
        }
    }
}
