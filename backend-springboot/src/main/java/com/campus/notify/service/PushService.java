package com.campus.notify.service;

import com.campus.notify.common.Constants;
import com.campus.notify.entity.*;
import com.campus.notify.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 推送服务:
 * 1. 审核通过后按订阅匹配生成站内/邮件任务;
 * 2. 自动识别截止时间, 生成 24h / 3h 两批提醒;
 * 3. 定时派发: 免打扰时段顺延(紧急公告有特权), 多条消息合并防轰炸。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int MAX_TASK_LIST_SIZE = 1000;

    private final NoticeRepository noticeRepository;
    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PushTaskRepository taskRepository;
    private final PushRecordRepository recordRepository;
    private final NotificationRepository notificationRepository;
    private final SubscriptionService subscriptionService;
    private final JavaMailSender mailSender;

    @Value("${app.push.quiet-start:22:00}")
    private String defaultQuietStart;

    @Value("${app.push.quiet-end:08:00}")
    private String defaultQuietEnd;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    // ------------------------------------------------------------ 生成任务
    @Transactional
    public int generateForNotice(Long noticeId) {
        Notice notice = noticeRepository.findById(noticeId).orElse(null);
        if (notice == null || !Constants.NoticeStatus.APPROVED.equals(notice.getStatus())) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        List<PushTask> batch = new ArrayList<>();
        List<User> students = userRepository.findAll().stream()
                .filter(u -> Constants.Role.STUDENT.equals(u.getRole())).toList();

        for (User user : students) {
            Subscription sub = subscriptionRepository.findByUserId(user.getId()).orElse(null);
            if (!subscriptionService.match(notice, user, sub)) {
                continue;
            }
            // 加权订阅匹配: 标签权重为 0 表示不想接收该类信息, 不生成推送任务
            if (!subscriptionService.pushAllowed(notice, sub)) {
                continue;
            }
            batch.add(buildTask(notice, user, Constants.Channel.IN_APP, now, Constants.BizType.NOTICE));
            if (sub != null && Boolean.TRUE.equals(sub.getEmailEnabled())
                    && user.getEmail() != null && !user.getEmail().isBlank()) {
                batch.add(buildTask(notice, user, Constants.Channel.EMAIL, now, Constants.BizType.NOTICE));
            }
            if (notice.getDeadline() != null) {
                for (int hours : new int[]{24, 3}) {
                    LocalDateTime plan = notice.getDeadline().minusHours(hours);
                    if (plan.isAfter(now)) {
                        batch.add(buildTask(notice, user, Constants.Channel.IN_APP, plan,
                                Constants.BizType.REMINDER));
                    }
                }
            }
        }
        if (!batch.isEmpty()) {
            taskRepository.saveAll(batch);
        }
        log.info("公告 {} 生成推送任务 {} 条", noticeId, batch.size());
        return batch.size();
    }

    private PushTask buildTask(Notice notice, User user, String channel, LocalDateTime plannedAt, String bizType) {
        return PushTask.builder()
                .noticeId(notice.getId()).userId(user.getId())
                .channel(channel).bizType(bizType).status(Constants.TaskStatus.PENDING)
                .plannedAt(plannedAt)
                .mergeCount(1).retryCount(0)
                .build();
    }

    /** 兜底: 进入 24h 截止窗口但还没有任务的公告, 补生成提醒 */
    @Transactional
    public void ensureUpcomingReminders() {
        LocalDateTime now = LocalDateTime.now();
        noticeRepository.findByStatusOrderByCreatedAtDesc(Constants.NoticeStatus.APPROVED).stream()
                .filter(n -> n.getDeadline() != null)
                .filter(n -> n.getDeadline().isAfter(now) && n.getDeadline().isBefore(now.plusHours(24)))
                .filter(n -> taskRepository.countByNoticeId(n.getId()) == 0)
                .forEach(n -> generateForNotice(n.getId()));
    }

    // ------------------------------------------------------------ 派发
    @Transactional
    public int dispatchDue() {
        LocalDateTime now = LocalDateTime.now();
        List<PushTask> due = taskRepository
                .findByStatusAndPlannedAtBeforeOrderByUserIdAscPlannedAtAsc(Constants.TaskStatus.PENDING, now);
        if (due.isEmpty()) {
            return 0;
        }
        Map<Long, List<PushTask>> byUser = due.stream()
                .collect(Collectors.groupingBy(PushTask::getUserId, LinkedHashMap::new, Collectors.toList()));

        int sent = 0;
        for (Map.Entry<Long, List<PushTask>> entry : byUser.entrySet()) {
            try {
                sent += dispatchUser(entry.getKey(), entry.getValue(), now);
            } catch (Exception e) {
                log.error("用户 {} 推送失败", entry.getKey(), e);
                entry.getValue().forEach(t -> {
                    t.setStatus(Constants.TaskStatus.FAILED);
                    t.setErrorMsg(trim(e.getMessage()));
                });
                taskRepository.saveAll(entry.getValue());
            }
        }
        return sent;
    }

    private int dispatchUser(Long userId, List<PushTask> tasks, LocalDateTime now) {
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            tasks.forEach(t -> t.setStatus(Constants.TaskStatus.CANCELED));
            taskRepository.saveAll(tasks);
            return 0;
        }
        Map<Long, Notice> notices = noticeRepository.findAllById(
                        tasks.stream().map(PushTask::getNoticeId).distinct().toList())
                .stream().collect(Collectors.toMap(Notice::getId, n -> n));
        List<Notice> valid = tasks.stream().map(t -> notices.get(t.getNoticeId()))
                .filter(Objects::nonNull)
                .filter(n -> Constants.NoticeStatus.APPROVED.equals(n.getStatus()))
                .distinct().toList();
        Set<Long> validIds = valid.stream().map(Notice::getId).collect(Collectors.toSet());
        // 公告已撤回/删除的任务直接作废, 避免每轮定时任务重复扫描
        tasks.stream().filter(t -> !validIds.contains(t.getNoticeId()))
                .forEach(t -> t.setStatus(Constants.TaskStatus.CANCELED));
        List<PushTask> deliverable = tasks.stream().filter(t -> validIds.contains(t.getNoticeId())).toList();
        if (deliverable.isEmpty()) {
            taskRepository.saveAll(tasks);
            return 0;
        }

        // 免打扰: 非紧急公告顺延到免打扰结束
        boolean urgent = valid.stream().anyMatch(n -> Boolean.TRUE.equals(n.getUrgent()));
        if (!urgent && inQuietHours(userId, LocalTime.now())) {
            LocalDateTime resume = quietEndTime(userId, now);
            deliverable.forEach(t -> t.setPlannedAt(resume));
            taskRepository.saveAll(tasks);
            log.info("用户 {} 处于免打扰时段, {} 条消息顺延至 {}", userId, deliverable.size(), resume);
            return 0;
        }

        boolean hasReminder = deliverable.stream().anyMatch(t -> Constants.BizType.REMINDER.equals(t.getBizType()));
        boolean hasInApp = deliverable.stream().anyMatch(t -> Constants.Channel.IN_APP.equals(t.getChannel()));
        if (hasInApp) {
            // 多条合并为一条站内通知, 防止消息轰炸
            String firstTitle = valid.get(0).getTitle();
            String title = (hasReminder ? "【截止提醒】" : "")
                    + firstTitle + (valid.size() > 1 ? " 等" + valid.size() + "条" : "");
            String content = valid.stream()
                    .map(n -> "• " + n.getTitle()
                            + (n.getDeadline() != null ? "（截止 " + n.getDeadline().format(DT_FMT) + "）" : ""))
                    .collect(Collectors.joining("\n"));
            notificationRepository.save(Notification.builder()
                    .userId(userId).noticeId(valid.get(0).getId())
                    .title(title).content(content).readFlag(false).build());
        }

        int count = 0;
        List<PushRecord> records = new ArrayList<>(deliverable.size());
        for (PushTask task : deliverable) {
            Notice notice = notices.get(task.getNoticeId());
            boolean success = true;
            if (Constants.Channel.EMAIL.equals(task.getChannel())) {
                success = sendEmail(user, notice);
            }
            task.setStatus(success ? Constants.TaskStatus.SENT : Constants.TaskStatus.FAILED);
            task.setSentAt(LocalDateTime.now());
            task.setMergeCount(valid.size());
            if (!success) {
                task.setErrorMsg("邮件发送失败");
            }
            records.add(PushRecord.builder()
                    .taskId(task.getId()).userId(userId).noticeId(task.getNoticeId())
                    .channel(task.getChannel()).success(success).build());
            count++;
        }
        recordRepository.saveAll(records);
        taskRepository.saveAll(tasks);
        return count;
    }

    private boolean sendEmail(User user, Notice notice) {
        if (!mailEnabled) {
            log.info("[模拟邮件] to={} subject={}", user.getEmail(), notice.getTitle());
            return true;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(user.getEmail());
            message.setSubject("【校园通知】" + notice.getTitle());
            message.setText((notice.getSummary() == null ? notice.getContent() : notice.getSummary())
                    + "\n\n—— 校园信息智能订阅系统");
            mailSender.send(message);
            return true;
        } catch (Exception e) {
            log.warn("邮件发送失败: {}", e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------ 免打扰计算
    boolean inQuietHours(Long userId, LocalTime now) {
        Subscription sub = subscriptionRepository.findByUserId(userId).orElse(null);
        LocalTime start = parseTime(sub == null ? null : sub.getQuietStart(), defaultQuietStart);
        LocalTime end = parseTime(sub == null ? null : sub.getQuietEnd(), defaultQuietEnd);
        if (start.equals(end)) {
            return false;
        }
        if (start.isBefore(end)) {
            return !now.isBefore(start) && now.isBefore(end);
        }
        return !now.isBefore(start) || now.isBefore(end);
    }

    private LocalDateTime quietEndTime(Long userId, LocalDateTime now) {
        Subscription sub = subscriptionRepository.findByUserId(userId).orElse(null);
        LocalTime start = parseTime(sub == null ? null : sub.getQuietStart(), defaultQuietStart);
        LocalTime end = parseTime(sub == null ? null : sub.getQuietEnd(), defaultQuietEnd);
        LocalDate date = now.toLocalDate();
        if (start.isBefore(end)) {
            return date.atTime(end);
        }
        if (now.toLocalTime().isBefore(end)) {
            return date.atTime(end);
        }
        return date.plusDays(1).atTime(end);
    }

    private static LocalTime parseTime(String value, String fallback) {
        try {
            return LocalTime.parse(value == null || value.isBlank() ? fallback : value, TIME_FMT);
        } catch (Exception e) {
            return LocalTime.parse(fallback, TIME_FMT);
        }
    }

    // ------------------------------------------------------------ 查询
    public List<PushTask> tasks(int limit) {
        int size = Math.max(1, Math.min(limit, MAX_TASK_LIST_SIZE));
        return taskRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, size));
    }

    public List<Map<String, Object>> myNotifications() {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(
                        com.campus.notify.security.SecurityUtils.userId())
                .stream().map(n -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", n.getId());
                    m.put("noticeId", n.getNoticeId());
                    m.put("title", n.getTitle());
                    m.put("content", n.getContent());
                    m.put("read", n.getReadFlag());
                    m.put("createdAt", n.getCreatedAt());
                    return m;
                }).toList();
    }

    @Transactional
    public void markRead(Long notificationId) {
        notificationRepository.findById(notificationId).ifPresent(n -> {
            if (n.getUserId().equals(com.campus.notify.security.SecurityUtils.userId())) {
                n.setReadFlag(true);
                notificationRepository.save(n);
            }
        });
    }

    private static String trim(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 480 ? s.substring(0, 480) : s;
    }
}
