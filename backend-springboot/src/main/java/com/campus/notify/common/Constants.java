package com.campus.notify.common;

/**
 * 业务枚举字符串集中定义, 避免角色/状态魔法值散落在各处。
 * 实体仍以字符串持久化, 这里作为唯一取值来源。
 */
public final class Constants {

    private Constants() {
    }

    /** 用户角色 */
    public static final class Role {
        public static final String STUDENT = "STUDENT";
        public static final String PUBLISHER = "PUBLISHER";
        public static final String ADMIN = "ADMIN";

        private Role() {
        }
    }

    /** 公告状态 */
    public static final class NoticeStatus {
        public static final String DRAFT = "DRAFT";
        public static final String PENDING = "PENDING";
        public static final String APPROVED = "APPROVED";
        public static final String REJECTED = "REJECTED";

        private NoticeStatus() {
        }
    }

    /** 推送任务状态 */
    public static final class TaskStatus {
        public static final String PENDING = "PENDING";
        public static final String SENT = "SENT";
        public static final String FAILED = "FAILED";
        public static final String CANCELED = "CANCELED";

        private TaskStatus() {
        }
    }

    /** 推送渠道 */
    public static final class Channel {
        public static final String IN_APP = "IN_APP";
        public static final String EMAIL = "EMAIL";

        private Channel() {
        }
    }

    /** 推送业务类型 */
    public static final class BizType {
        public static final String NOTICE = "NOTICE";
        public static final String REMINDER = "REMINDER";

        private BizType() {
        }
    }

    /** 用户行为类型 */
    public static final class BehaviorType {
        public static final String CLICK = "CLICK";
        public static final String READ = "READ";
        public static final String FAVORITE = "FAVORITE";
        public static final String DISLIKE = "DISLIKE";

        private BehaviorType() {
        }
    }
}
