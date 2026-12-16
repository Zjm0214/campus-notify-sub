package com.campus.notify.service;

import com.campus.notify.common.BusinessException;
import com.campus.notify.common.Constants;
import com.campus.notify.entity.User;
import com.campus.notify.repository.UserRepository;
import com.campus.notify.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/** 用户与角色管理 */
@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> ROLES = Set.of(Constants.Role.STUDENT, Constants.Role.PUBLISHER,
            Constants.Role.ADMIN);

    private final UserRepository userRepository;

    public User me() {
        return userRepository.findById(SecurityUtils.userId())
                .orElseThrow(() -> new BusinessException(401, "用户不存在"));
    }

    public List<User> list() {
        return userRepository.findAllByOrderByIdAsc();
    }

    public User updateRole(Long id, String role) {
        if (!ROLES.contains(role)) {
            throw new BusinessException("非法角色: " + role);
        }
        User user = userRepository.findById(id).orElseThrow(() -> new BusinessException("用户不存在"));
        user.setRole(role);
        return userRepository.save(user);
    }
}
