package org.zhinanzhen.b.service.pojo;

import lombok.Data;

@Data
/** 客户最新版本的查询结果，没有变化记录时 userId 可为空，但仍携带 epoch。 */
public class SyncHead {
    private String epoch;
    private Integer userId;
    /** 该网盘、客户范围的最大版本，版本允许跳号。 */
    private Long revision;
}
