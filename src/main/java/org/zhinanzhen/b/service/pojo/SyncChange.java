package org.zhinanzhen.b.service.pojo;

import lombok.Getter;
import lombok.Setter;

/** 单条变化携带当前文件信息和排序版本，删除时仅保证范围、数据库 id 及删除标记。 */
public class SyncChange extends CloudDiskFile {
    @Getter @Setter private Long revision;
}
