package org.zhinanzhen.b.service.pojo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.zhinanzhen.b.dao.pojo.OfficialDO;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.dao.pojo.UserDO;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
/** 同步启动响应，字段与桌面客户端的同名 DTO 对齐。 */
public class SyncBootstrapData {
    private AdminUserDO adminUser;
    private AdviserDO adviser;
    private OfficialDO official;
    private List<UserDO> users;
    /** 全量时为文件页，增量时含删除标记，删除标记可能没有云端 fileId。 */
    private List<CloudDiskFile> cloudDiskFiles;
    /** 当前同步协议为 2，增量作为该协议的可选扩展。 */
    private Integer protocolVersion;
    /** 全量下一页的数据库 id，增量模式下固定为 0。 */
    private Integer nextId;
    /** 当前客户组是否已经全部返回，为 false 时继续获取下一页。 */
    private Boolean complete;
    /** 后台是否具备重复身份写入所需的唯一索引。 */
    private Boolean metadataUpsertReady;
    /** 后台变更记录的有效标识，重装迁移后变化，客户端需重建全量缓存。 */
    private String syncEpoch;
    /** 客户 ID 到本次已返回版本的映射，必须和文件缓存一起持久化。 */
    private Map<Integer, Long> syncVersions;
    /** true 表示变化集合，false 或缺失表示当前响应走全量分页。 */
    private Boolean incremental;
}
