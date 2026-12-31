package org.zhinanzhen.b.dao;

import org.apache.ibatis.annotations.Param;
import org.zhinanzhen.b.dao.pojo.OpenApiTokenDO;

import java.util.Date;

/** 对外接口 Token 持久化操作。 */
public interface OpenApiTokenDAO {

    int addToken(OpenApiTokenDO token);

    OpenApiTokenDO getByToken(@Param("token") String token);

    int deleteByToken(@Param("token") String token);

    int deleteExpired(@Param("now") Date now);

    int invalidateOtherTokens(@Param("adminUserId") int adminUserId, @Param("excludeToken") String excludeToken);
}
