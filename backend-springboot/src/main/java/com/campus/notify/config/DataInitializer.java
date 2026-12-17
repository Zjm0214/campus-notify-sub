package com.campus.notify.config;

import com.campus.notify.common.Constants;
import com.campus.notify.entity.*;
import com.campus.notify.repository.*;
import com.campus.notify.service.AiClientService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 初始化演示数据(仅在用户表为空时执行):
 * 3 类角色账号、标签、订阅、公告、行为埋点、推送记录, 保证首次启动即可演示。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final TagRepository tagRepository;
    private final NoticeRepository noticeRepository;
    private final NoticeVersionRepository versionRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final UserBehaviorRepository behaviorRepository;
    private final FavoriteRepository favoriteRepository;
    private final PushRecordRepository pushRecordRepository;
    private final PushTaskRepository pushTaskRepository;
    private final PasswordEncoder passwordEncoder;
    private final AiClientService aiClientService;

    @Value("${app.demo.init-data:false}")
    private boolean initData;

    @Override
    @Transactional
    public void run(String... args) {
        if (!initData || userRepository.count() > 0) {
            return;
        }
        log.info("开始初始化演示数据 ...");

        User admin = userRepository.save(user("admin", "系统管理员", Constants.Role.ADMIN, null, null, "admin@campus.edu.cn"));
        User publisher = userRepository.save(user("publisher", "李老师", Constants.Role.PUBLISHER, null, null, "publisher@campus.edu.cn"));
        User student = userRepository.save(user("student", "王小明", Constants.Role.STUDENT, "2023", "计算机科学与技术", "student@campus.edu.cn"));
        User student2 = userRepository.save(user("student2", "陈静", Constants.Role.STUDENT, "2022", "软件工程", "student2@campus.edu.cn"));
        User student3 = userRepository.save(user("student3", "赵磊", Constants.Role.STUDENT, "2024", "人工智能", "student3@campus.edu.cn"));

        if (tagRepository.count() == 0) {
            tagRepository.saveAll(List.of(
                    tag("讲座", "#409EFF"), tag("竞赛", "#F56C6C"), tag("奖学金", "#E6A23C"),
                    tag("实习就业", "#67C23A"), tag("志愿活动", "#909399"), tag("考试安排", "#9B59B6"),
                    tag("校园安全", "#FF7F50"), tag("社团", "#00BFA5"), tag("选课", "#2D8CF0")));
        }

        subscriptionRepository.save(sub(student.getId(), "讲座,考试安排,选课", "2023", "计算机科学与技术",
                "讲座:5,考试安排:2,选课:3"));
        subscriptionRepository.save(sub(student2.getId(), "实习就业,竞赛", "2022", "软件工程",
                "实习就业:4,竞赛:2"));
        subscriptionRepository.save(sub(student3.getId(), "讲座,校园安全,奖学金", "2024", "人工智能",
                "讲座:3,校园安全:5,奖学金:1"));

        LocalDateTime now = LocalDateTime.now();
        Notice n1 = saveNotice(publisher.getId(), "关于2026年春季学期选课工作的通知",
                "各位同学: 2026年春季学期选课系统将于12月15日开放, 请登录教务系统完成选课。"
                        + "选课截止时间为2026年1月10日18:00, 逾期系统自动关闭。通识选修课每人限选两门, 请合理安排课表。",
                "教务通知", "选课,考试安排", false, now.plusDays(5), 126, 6, Constants.NoticeStatus.APPROVED,
                "2026年春季学期选课12月15日开放, 2026年1月10日18:00截止, 请登录教务系统完成选课。", "全体学生", 0.96, 0.86);
        Notice n2 = saveNotice(publisher.getId(), "图书馆延长开放时间的通知",
                "为方便同学们期末复习, 图书馆自本周起将闭馆时间延长至晚上23:00, 周末正常开放。"
                        + "请同学们遵守阅览秩序, 离开时带走个人物品。",
                "生活服务", "考试安排", false, null, 88, 5, Constants.NoticeStatus.APPROVED,
                "图书馆闭馆时间延长至23:00, 周末正常开放, 方便期末复习。", "全体学生", 0.91, 0.52);
        Notice n3 = saveNotice(publisher.getId(), "关于评选2025-2026学年国家奖学金的通知",
                "根据学校文件要求, 现开展国家奖学金评选工作。申请同学需学习成绩排名专业前10%, "
                        + "并于9月20日17:00前将申请表、成绩单及获奖证书复印件提交至学院办公室。",
                "奖助学金", "奖学金", false, now.plusDays(10), 64, 4, Constants.NoticeStatus.APPROVED,
                "国家奖学金评选启动, 成绩专业前10%可申请, 9月20日17:00前提交材料。", "全体本科生", 0.94, 0.78);
        Notice n4 = saveNotice(publisher.getId(), "2026届毕业生秋季校园招聘会",
                "学校将于10月25日在体育馆举办秋季校园招聘会, 共有三百余家企业参会, 提供软件开发、"
                        + "数据分析、产品运营等岗位。请毕业生携带简历准时参加, 入场需刷校园卡。",
                "就业实习", "实习就业", false, now.plusDays(3), 156, 3, Constants.NoticeStatus.APPROVED,
                "10月25日体育馆举办秋季招聘会, 300余家企业参会, 请毕业生携带简历参加。", "2026届毕业生", 0.97, 0.82);
        Notice n5 = saveNotice(publisher.getId(), "关于开展消防疏散演练的通知",
                "为提升同学们的安全意识, 本周四下午15:00将在学生宿舍区开展消防疏散演练。"
                        + "请全体同学听到警报后迅速有序撤离至操场集合, 严禁乘坐电梯。",
                "校园安全", "校园安全", true, now.plusDays(1), 210, 2, Constants.NoticeStatus.APPROVED,
                "本周四15:00宿舍区消防疏散演练, 请全体同学听到警报后有序撤离至操场。", "全体学生", 0.93, 0.95);
        Notice n6 = saveNotice(publisher.getId(), "人工智能前沿讲座: 大模型与智能体",
                "清华大学王教授将于12月15日19:00在图书馆报告厅作学术报告, 主题为大模型与智能体。"
                        + "本次讲座计入创新学分, 请有兴趣的同学于12月14日前扫码报名, 名额有限。",
                "讲座活动", "讲座", false, now.plusDays(2), 178, 1, Constants.NoticeStatus.APPROVED,
                "12月15日19:00图书馆报告厅, 清华大学王教授分享大模型与智能体, 报名截止12月14日。", "全体学生", 0.92, 0.74);
        Notice n7 = saveNotice(publisher.getId(), "防范电信网络诈骗宣传月活动",
                "近期电信网络诈骗案件高发, 请同学们下载国家反诈中心APP, 不轻信陌生来电, "
                        + "不向陌生账户转账。学校将开展反诈知识竞答, 参与即可获得纪念品。",
                "校园安全", "校园安全", true, null, 132, 0, Constants.NoticeStatus.APPROVED,
                "开展反诈宣传月, 请下载国家反诈中心APP, 不轻信陌生来电、不向陌生账户转账。", "全体学生", 0.9, 0.9);
        Notice n8 = saveNotice(publisher.getId(), "2026年上半年全国大学英语四六级考试报名通知",
                "2026年上半年四六级考试报名通道已开启, 报名截止2026年3月20日, 请及时完成缴费。"
                        + "考试时间为6月13日, 准考证打印时间另行通知。",
                "教务通知", "考试安排", false, now.plusDays(7), 97, 1, Constants.NoticeStatus.APPROVED,
                "四六级考试报名开启, 3月20日截止, 考试时间6月13日, 请及时缴费。", "全体学生", 0.95, 0.7);

        Notice pending1 = saveNotice(publisher.getId(), "校园十佳歌手大赛报名开始",
                "第十七届校园十佳歌手大赛开始报名, 报名截止11月20日, 欢迎有才艺的同学踊跃参加。"
                        + "初赛时间为11月25日, 地点大学生活动中心。",
                "讲座活动", "社团", false, now.plusDays(12), 0, 0, Constants.NoticeStatus.PENDING,
                "校园十佳歌手大赛报名开始, 11月20日截止, 初赛11月25日举行。", "全体学生", 0.88, 0.45);
        Notice pending2 = saveNotice(publisher.getId(), "关于补申请国家助学金的通知",
                "因部分同学错过集中申请时间, 学生资助中心开放补申请通道, 请符合条件的同学于12月18日前"
                        + "携带家庭经济情况说明到学生事务大厅办理。",
                "奖助学金", "奖学金", false, now.plusDays(8), 0, 0, Constants.NoticeStatus.PENDING,
                "国家助学金开放补申请, 12月18日前到学生事务大厅办理。", "家庭经济困难学生", 0.93, 0.8);
        saveNotice(publisher.getId(), "春季运动会志愿者招募",
                "春季运动会将于4月举行, 现招募赛事志愿者80名, 负责检录、计时与引导工作, 可认定志愿时长。",
                "生活服务", "志愿活动", false, now.plusDays(20), 0, 0, Constants.NoticeStatus.DRAFT,
                "春季运动会招募80名志愿者, 负责检录、计时与引导, 可认定志愿时长。", "全体学生", 0.85, 0.4);

        // 行为埋点: 为推荐算法提供隐式画像
        behavior(student.getId(), n1.getId(), Constants.BehaviorType.CLICK, 0);
        behavior(student.getId(), n1.getId(), Constants.BehaviorType.READ, 95);
        behavior(student.getId(), n6.getId(), Constants.BehaviorType.READ, 160);
        behavior(student.getId(), n6.getId(), Constants.BehaviorType.FAVORITE, 0);
        behavior(student.getId(), n8.getId(), Constants.BehaviorType.READ, 60);
        behavior(student.getId(), n3.getId(), Constants.BehaviorType.DISLIKE, 0);
        behavior(student2.getId(), n6.getId(), Constants.BehaviorType.READ, 120);
        behavior(student2.getId(), n4.getId(), Constants.BehaviorType.READ, 150);
        behavior(student2.getId(), n2.getId(), Constants.BehaviorType.CLICK, 0);
        behavior(student3.getId(), n1.getId(), Constants.BehaviorType.READ, 80);
        behavior(student3.getId(), n6.getId(), Constants.BehaviorType.FAVORITE, 0);
        behavior(student3.getId(), n8.getId(), Constants.BehaviorType.READ, 45);
        behavior(student3.getId(), n5.getId(), Constants.BehaviorType.READ, 70);
        favoriteRepository.save(Favorite.builder().userId(student.getId()).noticeId(n6.getId()).build());
        favoriteRepository.save(Favorite.builder().userId(student.getId()).noticeId(n4.getId()).build());

        // 近 7 天推送结果, 供大屏成功率/趋势图展示
        List<Notice> approved = List.of(n1, n2, n3, n4, n5, n6, n7, n8);
        for (int day = 6; day >= 0; day--) {
            for (int k = 0; k < 5; k++) {
                Notice n = approved.get((day + k) % approved.size());
                boolean success = !(day == 3 && k == 4) && !(day == 6 && k == 2);
                pushRecordRepository.save(PushRecord.builder()
                        .userId(k % 2 == 0 ? student.getId() : student2.getId())
                        .noticeId(n.getId()).channel(k % 3 == 0 ? Constants.Channel.EMAIL : Constants.Channel.IN_APP)
                        .success(success)
                        .sentAt(LocalDateTime.now().minusDays(day).withHour(9 + k))
                        .build());
            }
        }

        // 待派发任务: 30 秒内由定时任务自动合并发送, 便于演示"合并防轰炸"
        pushTaskRepository.save(PushTask.builder().noticeId(n6.getId()).userId(student.getId())
                .channel(Constants.Channel.IN_APP).bizType(Constants.BizType.NOTICE)
                .status(Constants.TaskStatus.PENDING).plannedAt(now).build());
        pushTaskRepository.save(PushTask.builder().noticeId(n1.getId()).userId(student.getId())
                .channel(Constants.Channel.IN_APP).bizType(Constants.BizType.NOTICE)
                .status(Constants.TaskStatus.PENDING).plannedAt(now).build());
        pushTaskRepository.save(PushTask.builder().noticeId(n1.getId()).userId(student.getId())
                .channel(Constants.Channel.EMAIL).bizType(Constants.BizType.NOTICE)
                .status(Constants.TaskStatus.PENDING).plannedAt(now).build());

        // 同步公告向量到 AI 服务(若 AI 未启动则静默失败, 后续审核的新公告仍会正常入库)
        approved.forEach(n -> aiClientService.indexNotice(n.getId(), n.getTitle() + " " + n.getContent(), n.getCategory()));

        log.info("演示数据初始化完成: admin/publisher/student, 初始密码 123456");
    }

    private User user(String username, String realName, String role, String grade, String major, String email) {
        return User.builder().username(username).password(passwordEncoder.encode("123456"))
                .realName(realName).role(role).grade(grade).major(major).email(email).build();
    }

    private Tag tag(String name, String color) {
        return Tag.builder().name(name).color(color).build();
    }

    private Subscription sub(Long userId, String tags, String grades, String majors, String tagWeights) {
        return Subscription.builder().userId(userId).tags(tags).tagWeights(tagWeights)
                .grades(grades).majors(majors)
                .filterExpr("").quietStart("22:00").quietEnd("08:00").emailEnabled(true).build();
    }

    private Notice saveNotice(Long publisherId, String title, String content, String category, String tags,
                              boolean urgent, LocalDateTime deadline, int views, int daysAgo, String status,
                              String summary, String audience, double confidence, double importance) {
        LocalDateTime created = LocalDateTime.now().minusDays(daysAgo).withHour(9).withMinute(30).withSecond(0).withNano(0);
        Notice notice = Notice.builder()
                .title(title).content(content).category(category).tags(tags)
                .targetGrades("").targetMajors("").status(status).publisherId(publisherId)
                .urgent(urgent).deadline(deadline).summary(summary)
                .aiCategory(category).aiConfidence(confidence).aiImportance(importance)
                .targetAudience(audience).viewCount(views)
                .createdAt(created).updatedAt(created)
                .approvedAt(Constants.NoticeStatus.APPROVED.equals(status) ? created : null)
                .build();
        notice = noticeRepository.save(notice);
        versionRepository.save(NoticeVersion.builder()
                .noticeId(notice.getId()).versionNo(1).title(title).content(content)
                .editorId(publisherId).changeNote("创建公告").build());
        return notice;
    }

    private void behavior(Long userId, Long noticeId, String type, int duration) {
        // 用固定公式代替 Math.random, 保证每次初始化生成相同的时间分布, 演示/测试可复现
        long hoursAgo = Math.floorMod(userId * 31 + noticeId * 17 + duration, 48);
        behaviorRepository.save(UserBehavior.builder()
                .userId(userId).noticeId(noticeId).type(type).durationSeconds(duration)
                .createdAt(LocalDateTime.now().minusHours(hoursAgo)).build());
    }
}
