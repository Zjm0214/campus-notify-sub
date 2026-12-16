package com.campus.notify.service;

import com.campus.notify.common.BusinessException;
import com.campus.notify.dto.UserResponse;
import com.campus.notify.entity.User;
import com.campus.notify.repository.UserRepository;
import com.campus.notify.security.JwtService;
import com.campus.notify.security.LoginAttemptService;
import com.campus.notify.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 登录鉴权服务 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final OperationLogService logService;
    private final LoginAttemptService loginAttemptService;

    public Map<String, Object> login(String username, String password) {
        String attemptKey = attemptKey(username);
        if (loginAttemptService.isLocked(attemptKey)) {
            long seconds = loginAttemptService.remainingLockSeconds(attemptKey);
            long minutes = Math.max(1, (seconds + 59) / 60);
            throw new BusinessException(429, "登录失败次数过多, 请 " + minutes + " 分钟后再试");
        }
        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null || !passwordEncoder.matches(password, user.getPassword())) {
            loginAttemptService.recordFailure(attemptKey);
            // 用 400 而非 401: 前端对 401 统一做"登录过期"跳转, 登录失败需展示具体原因
            throw new BusinessException(400, "用户名或密码错误");
        }
        loginAttemptService.reset(attemptKey);

        LoginUser principal = new LoginUser(user.getId(), user.getUsername(), user.getPassword(),
                user.getRole(), user.getRealName());
        String token = jwtService.generate(principal);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("user", UserResponse.from(user));
        logService.log(user.getId(), user.getUsername(), "LOGIN", "USER", user.getId(), "登录成功", null);
        return data;
    }

    private static String attemptKey(String username) {
        String ip = "unknown";
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            ip = attrs.getRequest().getRemoteAddr();
        }
        return (username == null ? "" : username.toLowerCase(Locale.ROOT)) + "@" + ip;
    }
}
