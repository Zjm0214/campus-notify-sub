package com.campus.notify.service;

import com.campus.notify.entity.Subscription;
import com.campus.notify.repository.NoticeRepository;
import com.campus.notify.repository.NotificationRepository;
import com.campus.notify.repository.PushRecordRepository;
import com.campus.notify.repository.PushTaskRepository;
import com.campus.notify.repository.SubscriptionRepository;
import com.campus.notify.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 免打扰时段计算: 重点覆盖跨午夜窗口 */
class PushServiceQuietHoursTest {

    private static final Long USER_ID = 1L;

    private final SubscriptionRepository subscriptionRepository = mock(SubscriptionRepository.class);
    private PushService pushService;

    @BeforeEach
    void setUp() {
        pushService = new PushService(
                mock(NoticeRepository.class),
                mock(UserRepository.class),
                subscriptionRepository,
                mock(PushTaskRepository.class),
                mock(PushRecordRepository.class),
                mock(NotificationRepository.class),
                mock(SubscriptionService.class),
                mock(JavaMailSender.class));
        ReflectionTestUtils.setField(pushService, "defaultQuietStart", "22:00");
        ReflectionTestUtils.setField(pushService, "defaultQuietEnd", "08:00");
    }

    @Test
    void defaultWindowCrossesMidnight() {
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(22, 0)), "22:00 为起始边界, 应静默");
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(23, 30)), "午夜前应静默");
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(0, 0)), "午夜整点应静默");
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(7, 59)), "凌晨应静默");
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(8, 0)), "08:00 为结束边界, 应恢复推送");
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(12, 0)), "白天不应静默");
    }

    @Test
    void customWindowCrossesMidnight() {
        Subscription sub = Subscription.builder().userId(USER_ID)
                .quietStart("23:00").quietEnd("07:00").build();
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(sub));

        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(23, 0)));
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(3, 15)));
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(7, 0)));
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(22, 59)));
    }

    @Test
    void customWindowWithinSameDay() {
        Subscription sub = Subscription.builder().userId(USER_ID)
                .quietStart("12:00").quietEnd("14:00").build();
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(sub));

        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(11, 59)));
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(12, 0)));
        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(13, 30)));
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(14, 0)));
    }

    @Test
    void sameStartAndEndDisablesQuietHours() {
        Subscription sub = Subscription.builder().userId(USER_ID)
                .quietStart("08:00").quietEnd("08:00").build();
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(sub));

        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(8, 0)));
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(23, 0)));
    }

    @Test
    void invalidConfigFallsBackToDefault() {
        Subscription sub = Subscription.builder().userId(USER_ID)
                .quietStart("not-a-time").quietEnd("").build();
        when(subscriptionRepository.findByUserId(USER_ID)).thenReturn(Optional.of(sub));

        assertTrue(pushService.inQuietHours(USER_ID, LocalTime.of(23, 0)));
        assertFalse(pushService.inQuietHours(USER_ID, LocalTime.of(9, 0)));
    }
}
