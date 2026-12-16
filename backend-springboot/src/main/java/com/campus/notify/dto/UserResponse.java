package com.campus.notify.dto;

import com.campus.notify.entity.User;

import java.time.LocalDateTime;

/** 用户响应 DTO(不含密码) */
public record UserResponse(
        Long id,
        String username,
        String realName,
        String role,
        String grade,
        String major,
        String email,
        LocalDateTime createdAt) {

    public static UserResponse from(User user) {
        if (user == null) {
            return null;
        }
        return new UserResponse(user.getId(), user.getUsername(), user.getRealName(), user.getRole(),
                user.getGrade(), user.getMajor(), user.getEmail(), user.getCreatedAt());
    }
}
