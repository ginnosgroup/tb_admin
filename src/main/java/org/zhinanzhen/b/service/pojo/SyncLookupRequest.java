package org.zhinanzhen.b.service.pojo;

import lombok.Data;
import java.util.List;

/** 有范围的批量路径查询，成功返回空集合表示目标不存在，失败不能当作不存在。 */
@Data
public class SyncLookupRequest {
    private String driveId;
    /** 至多 300 个目标，每项由客户 ID 与云端相对路径唯一描述。 */
    private List<Key> keys;

    @Data
    public static class Key {
        private Integer userId;
        private String relativePath;
    }
}
