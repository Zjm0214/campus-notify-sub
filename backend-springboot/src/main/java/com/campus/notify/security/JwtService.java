package com.campus.notify.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/** JWT 签发与解析 */
@Slf4j
@Component
public class JwtService {

    private static final String DEFAULT_SECRET = "campus-notify-sub-2026-secret-key-change-me-please";

    private final SecretKey key;
    private final long expireMillis;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expire-hours:12}") long expireHours) {
        if (secret == null || DEFAULT_SECRET.equals(secret)) {
            log.warn("正在使用默认 JWT 密钥, 生产环境必须通过环境变量 JWT_SECRET 覆盖默认值");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expireMillis = expireHours * 3600_000L;
    }

    public String generate(LoginUser user) {
        Date now = new Date();
        return Jwts.builder()
                .subject(user.getUsername())
                .claim("uid", user.getId())
                .claim("role", user.getRole())
                .claim("realName", user.getRealName())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMillis))
                .signWith(key)
                .compact();
    }

    public LoginUser parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload();
        Number uid = (Number) claims.get("uid");
        return new LoginUser(uid.longValue(), claims.getSubject(), "", (String) claims.get("role"),
                (String) claims.get("realName"));
    }
}
