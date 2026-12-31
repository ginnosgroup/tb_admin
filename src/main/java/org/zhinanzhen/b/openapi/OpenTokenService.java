package org.zhinanzhen.b.openapi;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 对外接口 Token 的签发和校验。
 * 当前版本保存在当前应用实例内存中，固定有效期为 24 小时；应用重启后需要重新认证。
 */
@Component
public class OpenTokenService {

    public static final long TOKEN_TTL_SECONDS = 24L * 60 * 60;
    public static final long TOKEN_TTL_MILLIS = TOKEN_TTL_SECONDS * 1000;

    private final Map<String, TokenSession> sessions = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();
    private final LongSupplier clock;

    public OpenTokenService() {
        this(System::currentTimeMillis);
    }

    OpenTokenService(LongSupplier clock) {
        this.clock = clock;
    }

    /** 为通过账号密码校验的后台用户签发独立 Token。 */
    public OpenTokenResponse issue(int adminUserId, String username) {
        long now = clock.getAsLong();
        removeExpired(now);
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        long expiresAt = now + TOKEN_TTL_MILLIS;
        sessions.put(token, new TokenSession(adminUserId, username, expiresAt));
        return new OpenTokenResponse(token, TOKEN_TTL_SECONDS, expiresAt);
    }

    /** 过期 Token 会同时从内存删除，不能继续调用数据接口。 */
    public boolean isValid(String token) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        TokenSession session = sessions.get(token);
        if (session == null) {
            return false;
        }
        if (session.expiresAt <= clock.getAsLong()) {
            sessions.remove(token, session);
            return false;
        }
        return true;
    }

    private void removeExpired(long now) {
        for (Map.Entry<String, TokenSession> entry : sessions.entrySet()) {
            if (entry.getValue().expiresAt <= now) {
                sessions.remove(entry.getKey(), entry.getValue());
            }
        }
    }

    private static class TokenSession {
        private final int adminUserId;
        private final String username;
        private final long expiresAt;

        private TokenSession(int adminUserId, String username, long expiresAt) {
            this.adminUserId = adminUserId;
            this.username = username;
            this.expiresAt = expiresAt;
        }
    }
}
