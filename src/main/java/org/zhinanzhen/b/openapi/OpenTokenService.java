package org.zhinanzhen.b.openapi;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.dao.OpenApiTokenDAO;
import org.zhinanzhen.b.dao.pojo.OpenApiTokenDO;

import javax.annotation.Resource;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Date;
import java.util.function.LongSupplier;

/**
 * 对外接口 Token 的签发和校验。
 * Token 持久化到 b_open_api_token 表，固定有效期为 30 天，应用重启后仍可校验。
 */
@Component
public class OpenTokenService {

    public static final long TOKEN_TTL_SECONDS = 30L * 24 * 60 * 60;
    public static final long TOKEN_TTL_MILLIS = TOKEN_TTL_SECONDS * 1000;

    private final SecureRandom secureRandom = new SecureRandom();
    private LongSupplier clock = System::currentTimeMillis;

    @Resource
    private OpenApiTokenDAO tokenDao;

    public OpenTokenService() {
    }

    OpenTokenService(OpenApiTokenDAO tokenDao, LongSupplier clock) {
        this.tokenDao = tokenDao;
        this.clock = clock;
    }

    /** 签发新 Token，并在同一事务中将该账号的其他 Token 标记删除。 */
    @Transactional(rollbackFor = Exception.class)
    public OpenTokenResponse issue(int adminUserId, String username) {
        long now = clock.getAsLong();
        tokenDao.deleteExpired(new Date(now));

        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        long expiresAt = now + TOKEN_TTL_MILLIS;

        OpenApiTokenDO tokenDO = new OpenApiTokenDO();
        tokenDO.setToken(token);
        tokenDO.setAdminUserId(adminUserId);
        tokenDO.setUsername(username);
        tokenDO.setGmtCreate(new Date(now));
        tokenDO.setExpiresAt(new Date(expiresAt));
        tokenDO.setIsDelete(false);
        if (tokenDao.addToken(tokenDO) <= 0) {
            throw new IllegalStateException("Token保存失败");
        }
        tokenDao.invalidateOtherTokens(adminUserId, token);
        return new OpenTokenResponse(token, TOKEN_TTL_SECONDS, expiresAt);
    }

    /** 从数据库校验 Token；过期记录会删除，系统重启不影响未过期 Token。 */
    public boolean isValid(String token) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        OpenApiTokenDO tokenDO = tokenDao.getByToken(token);
        if (tokenDO == null || Boolean.TRUE.equals(tokenDO.getIsDelete())) {
            return false;
        }
        Date expiresAt = tokenDO.getExpiresAt();
        if (expiresAt == null || expiresAt.getTime() <= clock.getAsLong()) {
            tokenDao.deleteByToken(token);
            return false;
        }
        return true;
    }
}
