package org.zhinanzhen.b.service.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
/** 全量和增量共用请求，服务端依据 epoch 与客户版本决定是否复用缓存。 */
public class SyncBootstrapRequest {
    /** 协议 2 控制器会用登录会话中的账号覆盖此字段。 */
    private String username;
    private String driveId;
    /** 本次加载范围，最多 200 个客户。 */
    private List<Integer> userIds;
    private Integer protocolVersion;
    /** 全量分页游标，第一页传 0，后续传上一页 nextId。 */
    private Integer afterId;
    /** 每页 1 到 1000 条，后台额外多查一条判断是否结束。 */
    private Integer pageSize;
    /** 首次请求需要账号和客户名称，后续页可设 false。 */
    private Boolean includeContext;
    /** 本地保存的后台有效标识，不一致时后台切回全量。 */
    private String syncEpoch;
    /** null 表示旧客户端，空对象表示首次支持增量，非空对象传各客户上次版本。 */
    private Map<Integer, Long> syncVersions;
}
