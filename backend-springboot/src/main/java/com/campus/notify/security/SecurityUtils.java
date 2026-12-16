package com.campus.notify.security;

import com.campus.notify.common.BusinessException;
import com.campus.notify.common.Constants;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 当前登录用户的便捷访问 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static LoginUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser user)) {
            throw new BusinessException(401, "未登录");
        }
        return user;
    }

    public static Long userId() {
        return current().getId();
    }

    public static boolean isAdmin() {
        return Constants.Role.ADMIN.equals(current().getRole());
    }

    public static boolean isPublisher() {
        String role = current().getRole();
        return Constants.Role.PUBLISHER.equals(role) || Constants.Role.ADMIN.equals(role);
    }
}
