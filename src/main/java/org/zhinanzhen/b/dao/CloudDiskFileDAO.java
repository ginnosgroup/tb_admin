package org.zhinanzhen.b.dao;

import org.apache.ibatis.annotations.Param;
import org.zhinanzhen.b.dao.pojo.UserCloud;
import org.zhinanzhen.b.service.pojo.CloudDiskFile;
import org.zhinanzhen.b.service.pojo.SyncLookupRequest;
import org.zhinanzhen.b.service.pojo.SyncHead;
import org.zhinanzhen.b.service.pojo.SyncChange;

import java.util.Date;
import java.util.List;

public interface CloudDiskFileDAO {

    int add(CloudDiskFile cloudDiskFile);

    /** 依赖完整的 drive_id + file_id 唯一索引，实现可重试的批量写入。 */
    int batchUpsert(@Param("list") List<CloudDiskFile> list);

    /** 检查完整唯一索引，列前缀索引不能作为相同身份重试的依据。 */
    int countSyncUniqueIndex();

    /** 检查三张辅助表是否都已安装，未安装时继续全量分页。 */
    int countSyncDeltaTables();

    /** 读取 epoch 与每个客户的最新版本，未发生变化的客户可省略文件查询。 */
    List<SyncHead> listSyncHeads(@Param("driveId") String driveId, @Param("userIds") List<Integer> userIds);

    /** 查询客户游标之后的最新变化，包含移动或删除后的旧范围删除标记。 */
    List<SyncChange> listSyncChanges(@Param("driveId") String driveId,
                                     @Param("cursors") List<SyncHead> cursors, @Param("limit") int limit);

    CloudDiskFile getById(@Param("id") Integer id, @Param("parentFileId") String parentFileId, @Param("fileId") String fileId, @Param("folderName") String folderName, @Param("userId") Integer userId);

    CloudDiskFile getRootFolderByUserId(@Param("userId") Integer userId);

    int update(CloudDiskFile cloudDiskFile);

    int updateShareLink(@Param("id") Integer id, @Param("shareLink") String shareLink,
                        @Param("shareUrlExpiration") Date shareUrlExpiration);

    List<CloudDiskFile> listByParentFileId(@Param("id") Integer id, @Param("parentFileId") String parentFileId,
                                           @Param("name") String name, @Param("applicantId") Integer applicantId, @Param("userId") Integer userId,
                                           @Param("offset") int offset, @Param("rows") int rows);

    int count(@Param("id") Integer id, @Param("parentFileId") String parentFileId, @Param("name") String name,@Param("applicantId") Integer applicantId,@Param("userId") Integer userId);

    List<CloudDiskFile> listByRelativePath(@Param("oldRelativePath") String oldRelativePath);

    CloudDiskFile getCloudDisk(String relativePath);

    Long listByOfficialId(@Param("officialId") Integer officialId, @Param("userId") int userId);

    Long listByAdviserId(@Param("adviserId") Integer adviserId, @Param("userId") int userId);

    int updateofficialId(@Param("oldOfficialId") Integer oldOfficialId, @Param("newOfficialId") Integer newOfficialId);

    void addUserCloud(UserCloud userCloud);

    UserCloud getUserCloud(@Param("adviserId") Integer adviserId, @Param("officialId") Integer officialId, @Param("id") Integer id, @Param("email") String email, @Param("phone") String phone);

    List<UserCloud> listUserCloud(@Param("userName") String userName, @Param("email") String email, @Param("offset") int offset, @Param("rows") int rows);

    List<UserCloud> listUserCloudBycondition(String driveId);

    int countUserCloud(@Param("userName") String userName, @Param("email") String email);

    void deleteUserCloud(Integer id);

    List<CloudDiskFile> listByUserIds(@Param("userIds") List<Integer> userIds);
    List<CloudDiskFile> listByDriveId(@Param("driveId") String driveId);

    List<CloudDiskFile> listForSync(@Param("driveId") String driveId, @Param("userIds") List<Integer> userIds);

    /** 使用递增数据库 id 游标分页，limit 由服务层传入 pageSize + 1。 */
    List<CloudDiskFile> listForSyncPage(@Param("driveId") String driveId,
            @Param("userIds") List<Integer> userIds, @Param("afterId") int afterId, @Param("limit") int limit);

    /** 按网盘、客户和云端路径精确批量查询，禁止退化为整张文件表读取。 */
    List<CloudDiskFile> lookupForSync(@Param("driveId") String driveId,
            @Param("keys") List<SyncLookupRequest.Key> keys);

    List<CloudDiskFile> listByFileIds(@Param("fileIds") List<String> fileIds);

    /** 迁移专用：强制更新 fileId, driveId, domainId, parentFileId, fileSize */
    int updateForMigration(CloudDiskFile cloudDiskFile);

    /** 批量更新：按 id 列表批量更新 driveId, domainId, parentFileId */
    int batchUpdateForMigration(@Param("list") List<CloudDiskFile> list);
}
