package org.zhinanzhen.b.dao.pojo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/** 对外接口认证 Token 数据库对象。 */
@Data
public class OpenApiTokenDO implements Serializable {

    private static final long serialVersionUID = 1L;

    private int id;
    private String token;
    private int adminUserId;
    private String username;
    private Date gmtCreate;
    private Date expiresAt;
    private Boolean isDelete;
}
