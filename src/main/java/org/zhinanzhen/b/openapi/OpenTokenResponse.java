package org.zhinanzhen.b.openapi;

import lombok.Data;

/** 对外认证成功后的 Token 信息。 */
@Data
public class OpenTokenResponse {

    private final String token;
    private final String tokenType;
    private final long expiresIn;
    private final long expiresAt;

    public OpenTokenResponse(String token, long expiresIn, long expiresAt) {
        this.token = token;
        this.tokenType = "Bearer";
        this.expiresIn = expiresIn;
        this.expiresAt = expiresAt;
    }
}
