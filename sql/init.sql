-- =============================================================
-- 校园信息智能订阅系统 数据库初始化脚本
-- MySQL 8.0+(中文全文索引需 5.7+ 的 ngram 分词器)  执行方式: mysql -uroot -p < init.sql
-- 说明: 本脚本是 MySQL 正式环境的唯一建表真源(后端 ddl-auto=none, 不做自动建表),
--       启动后端前必须先执行本脚本, 否则会因缺表启动失败。
--       演示账号不在本脚本中插入: 仅在 DEMO_INIT_DATA=true(dev profile 默认开启)
--       且用户表为空时, 由后端 DataInitializer 用 BCrypt 写入 5 个账号。
--       H2 dev/test profile 使用 Hibernate 自动建表, 与这里保持字段一致。
-- =============================================================
CREATE DATABASE IF NOT EXISTS campus_notify DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE campus_notify;

-- 用户表
CREATE TABLE IF NOT EXISTS sys_user (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    username    VARCHAR(50)  NOT NULL UNIQUE COMMENT '登录名',
    password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码',
    real_name   VARCHAR(50)  NOT NULL COMMENT '姓名',
    role        VARCHAR(20)  NOT NULL COMMENT 'STUDENT/PUBLISHER/ADMIN',
    grade       VARCHAR(20)  DEFAULT NULL COMMENT '年级 如2023',
    major       VARCHAR(50)  DEFAULT NULL COMMENT '专业',
    email       VARCHAR(100) DEFAULT NULL,
    created_at  DATETIME     DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- 标签字典
CREATE TABLE IF NOT EXISTS tag (
    id    BIGINT PRIMARY KEY AUTO_INCREMENT,
    name  VARCHAR(30) NOT NULL UNIQUE,
    color VARCHAR(20) DEFAULT '#409EFF'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订阅标签字典';

-- 公告表
CREATE TABLE IF NOT EXISTS notice (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    title           VARCHAR(200) NOT NULL,
    content         TEXT         NOT NULL,
    category        VARCHAR(50)  DEFAULT NULL,
    tags            VARCHAR(255) DEFAULT '' COMMENT '逗号分隔标签',
    target_grades   VARCHAR(200) DEFAULT '' COMMENT '逗号分隔目标年级',
    target_majors   VARCHAR(300) DEFAULT '' COMMENT '逗号分隔目标专业',
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/APPROVED/REJECTED',
    publisher_id    BIGINT       DEFAULT NULL,
    urgent          TINYINT(1)   DEFAULT 0,
    deadline        DATETIME     DEFAULT NULL COMMENT '报名/提交截止时间',
    summary         TEXT         DEFAULT NULL COMMENT 'AI 摘要',
    ai_category     VARCHAR(50)  DEFAULT NULL,
    ai_confidence   DOUBLE       DEFAULT NULL,
    ai_importance   DOUBLE       DEFAULT NULL,
    target_audience VARCHAR(200) DEFAULT NULL COMMENT 'AI 抽取的面向人群',
    reject_reason   VARCHAR(255) DEFAULT NULL,
    view_count      INT          DEFAULT 0,
    created_at      DATETIME     DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    approved_at     DATETIME     DEFAULT NULL,
    INDEX idx_notice_status (status),
    INDEX idx_notice_category (category),
    INDEX idx_notice_deadline (deadline),
    INDEX idx_notice_publisher (publisher_id),
    -- 中文全文索引(ngram 分词), 避免关键词 like '%kw%' 全表扫描;
    -- 后端检测到索引/数据库不支持时会自动降级为 LIKE。
    -- 已有库可手动补: ALTER TABLE notice ADD FULLTEXT KEY ft_notice_text (title, content) WITH PARSER ngram;
    FULLTEXT KEY ft_notice_text (title, content) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公告表';

-- 公告版本留存
CREATE TABLE IF NOT EXISTS notice_version (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    notice_id   BIGINT       NOT NULL,
    version_no  INT          NOT NULL,
    title       VARCHAR(200) NOT NULL,
    content     TEXT         NOT NULL,
    editor_id   BIGINT       DEFAULT NULL,
    change_note VARCHAR(255) DEFAULT NULL,
    created_at  DATETIME     DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_version_notice (notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='公告版本记录';

-- 订阅配置
CREATE TABLE IF NOT EXISTS subscription (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id       BIGINT NOT NULL UNIQUE,
    tags          VARCHAR(255) DEFAULT '' COMMENT '逗号分隔标签',
    grades        VARCHAR(200) DEFAULT '' COMMENT '逗号分隔年级',
    majors        VARCHAR(300) DEFAULT '' COMMENT '逗号分隔专业',
    filter_expr   VARCHAR(500) DEFAULT '' COMMENT '自定义筛选表达式',
    tag_weights   VARCHAR(500) DEFAULT '' COMMENT '逗号分隔标签权重 tag:weight, 0-5, 0 表示不接收该类推送',
    quiet_start   VARCHAR(10)  DEFAULT '22:00' COMMENT '免打扰开始',
    quiet_end     VARCHAR(10)  DEFAULT '08:00' COMMENT '免打扰结束',
    email_enabled TINYINT(1)   DEFAULT 1,
    updated_at    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订阅配置';

-- 已有库补字段(新建库无需执行):
-- ALTER TABLE subscription ADD COLUMN tag_weights VARCHAR(500) DEFAULT '' COMMENT '逗号分隔标签权重 tag:weight';

-- 用户行为埋点
CREATE TABLE IF NOT EXISTS user_behavior (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id          BIGINT      NOT NULL,
    notice_id        BIGINT      NOT NULL,
    type             VARCHAR(20) NOT NULL COMMENT 'CLICK/READ/FAVORITE/DISLIKE',
    duration_seconds INT         DEFAULT 0,
    created_at       DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_behavior_user (user_id),
    INDEX idx_behavior_notice (notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户行为埋点';

-- 收藏
CREATE TABLE IF NOT EXISTS favorite (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id    BIGINT NOT NULL,
    notice_id  BIGINT NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_fav (user_id, notice_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收藏表';

-- 站内通知(推送消息)
CREATE TABLE IF NOT EXISTS notification (
    id         BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id    BIGINT NOT NULL,
    notice_id  BIGINT DEFAULT NULL,
    title      VARCHAR(200) NOT NULL,
    content    TEXT,
    read_flag  TINYINT(1) DEFAULT 0,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notification_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内通知';

-- 推送任务
CREATE TABLE IF NOT EXISTS push_task (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    notice_id    BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    channel      VARCHAR(20) NOT NULL DEFAULT 'IN_APP' COMMENT 'IN_APP/EMAIL',
    biz_type     VARCHAR(20) NOT NULL DEFAULT 'NOTICE' COMMENT 'NOTICE/REMINDER',
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SENT/FAILED/CANCELED',
    planned_at   DATETIME    NOT NULL COMMENT '计划发送时间',
    sent_at      DATETIME    DEFAULT NULL,
    merge_count  INT         DEFAULT 1 COMMENT '合并条数(防轰炸)',
    retry_count  INT         DEFAULT 0,
    error_msg    VARCHAR(500) DEFAULT NULL,
    created_at   DATETIME    DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_task_status (status),
    INDEX idx_task_planned (planned_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='推送任务';

-- 推送结果记录(成功率统计)
CREATE TABLE IF NOT EXISTS push_record (
    id        BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id   BIGINT   DEFAULT NULL,
    user_id   BIGINT   NOT NULL,
    notice_id BIGINT   NOT NULL,
    channel   VARCHAR(20) NOT NULL,
    success   TINYINT(1) DEFAULT 1,
    sent_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_record_time (sent_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='推送结果记录';

-- 操作日志
CREATE TABLE IF NOT EXISTS operation_log (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id     BIGINT       DEFAULT NULL,
    username    VARCHAR(50)  DEFAULT NULL,
    action      VARCHAR(50)  NOT NULL,
    target_type VARCHAR(30)  DEFAULT NULL,
    target_id   BIGINT       DEFAULT NULL,
    detail      VARCHAR(500) DEFAULT NULL,
    ip          VARCHAR(50)  DEFAULT NULL,
    created_at  DATETIME     DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_log_time (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志';

-- 基础标签
INSERT INTO tag(name, color) VALUES
('讲座', '#409EFF'), ('竞赛', '#F56C6C'), ('奖学金', '#E6A23C'),
('实习就业', '#67C23A'), ('志愿活动', '#909399'), ('考试安排', '#9B59B6'),
('校园安全', '#FF7F50'), ('社团', '#00BFA5'), ('选课', '#2D8CF0')
ON DUPLICATE KEY UPDATE color = VALUES(color);
