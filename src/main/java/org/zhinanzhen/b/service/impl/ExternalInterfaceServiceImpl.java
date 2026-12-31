package org.zhinanzhen.b.service.impl;

import org.apache.commons.collections.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.dao.CloudDiskFileDAO;
import org.zhinanzhen.b.dao.OfficialDAO;
import org.zhinanzhen.b.dao.ServiceOrderDAO;
import org.zhinanzhen.b.dao.pojo.OfficialDO;
import org.zhinanzhen.b.service.ExternalInterfaceService;
import org.zhinanzhen.b.service.pojo.CloudDiskFile;
import org.zhinanzhen.b.service.pojo.SyncBootstrapData;
import org.zhinanzhen.b.service.pojo.SyncBootstrapRequest;
import org.zhinanzhen.b.service.pojo.SyncChange;
import org.zhinanzhen.b.service.pojo.SyncHead;
import org.zhinanzhen.b.service.pojo.SyncLookupRequest;
import org.zhinanzhen.b.service.pojo.UserDTO;
import org.zhinanzhen.tb.dao.AdminUserDAO;
import org.zhinanzhen.tb.dao.AdviserDAO;
import org.zhinanzhen.tb.dao.UserDAO;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.dao.pojo.UserDO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.regex.Pattern;

@Service
public class ExternalInterfaceServiceImpl implements ExternalInterfaceService {

    private volatile long uniqueIndexCheckedAt;
    private volatile boolean uniqueIndexReady;

    /** 每 60 秒检查一次云端身份唯一索引，它是同一 fileId 重试写入不产生重复行的前提。 */
    private synchronized boolean isSyncUniqueIndexReady() {
        if (System.currentTimeMillis() - uniqueIndexCheckedAt > 60000L) {
            uniqueIndexReady = cloudDiskFileDAO.countSyncUniqueIndex() > 0;
            uniqueIndexCheckedAt = System.currentTimeMillis();
        }
        return uniqueIndexReady;
    }

    @Autowired
    private CloudDiskFileDAO cloudDiskFileDAO;

    @Autowired
    private UserDAO userDAO;

    @Autowired
    private OfficialDAO officialDAO;

    @Autowired
    private AdviserDAO adviserDAO;

    @Autowired
    private AdminUserDAO adminUserDAO;

    @Autowired
    private ServiceOrderDAO serviceOrderDAO;

    @Override
    public Integer addCloudDiskFile(String applicantId, String adviserId, String name, String type, String shareLink,
                                    String parentFileId, String domainId, String driveId, String fileId, String officialId,
                                    String userId, String operator, String relativePath, String fileSize, String downloadUrl, String hashCode) {
        CloudDiskFile cloudDiskFile = new CloudDiskFile();
        if (applicantId != null && !"null".equals(applicantId)) {
            cloudDiskFile.setApplicantId(Integer.valueOf(applicantId));
        }
        if (adviserId != null && !"null".equals(adviserId)) {
            cloudDiskFile.setAdviserId(Integer.valueOf(adviserId));
        }
        if (name != null && !"null".equals(name)) {
            cloudDiskFile.setName(name);
        }
        if (type != null && !"null".equals(type)) {
            cloudDiskFile.setType(type);
        }
        if (shareLink != null && !"null".equals(shareLink)) {
            cloudDiskFile.setShareLink(shareLink);
        }
        if (parentFileId != null && !"null".equals(parentFileId)) {
            cloudDiskFile.setParentFileId(parentFileId);
        }
        if (domainId != null && !"null".equals(domainId)) {
            cloudDiskFile.setDomainId(domainId);
        }
        if (driveId != null && !"null".equals(driveId)) {
            cloudDiskFile.setDriveId(driveId);
        }
        if (fileId != null && !"null".equals(fileId)) {
            cloudDiskFile.setFileId(fileId);
        }
        if (officialId != null && !"null".equals(officialId)) {
            cloudDiskFile.setOfficialId(Integer.valueOf(officialId));
        }
        if (operator != null && !"null".equals(operator)) {
            cloudDiskFile.setOperator(operator);
        }
        if (relativePath != null && !"null".equals(relativePath)) {
            cloudDiskFile.setRelativePath(relativePath);
        }
        if (fileSize != null && !"null".equals(fileSize)) {
            cloudDiskFile.setFileSize(Long.parseLong(fileSize));
        }
        if (downloadUrl != null && !"null".equals(downloadUrl)) {
            cloudDiskFile.setDownloadUrl(downloadUrl);
        }
        if (userId != null && !"null".equals(userId)) {
            cloudDiskFile.setUserId(Integer.valueOf(userId));
        }
        if (hashCode != null && !"null".equals(hashCode)) {
            cloudDiskFile.setHashCode(hashCode);
        }
        return cloudDiskFileDAO.add(cloudDiskFile);
    }

    @Override
    // 整批共用一个事务，任何失败都回滚，客户端只有收到完整确认才清理队列。
    @Transactional(rollbackFor = Exception.class)
    public Integer batchUpsertCloudDiskFiles(List<CloudDiskFile> cloudDiskFiles) {
        if (cloudDiskFiles == null || cloudDiskFiles.isEmpty()) {
            return 0;
        }
        if (cloudDiskFiles.size() > 500) {
            throw new IllegalArgumentException("A metadata batch cannot contain more than 500 records");
        }
        for (CloudDiskFile cloudDiskFile : cloudDiskFiles) {
            if (cloudDiskFile == null
                    || cloudDiskFile.getDriveId() == null || cloudDiskFile.getDriveId().trim().isEmpty()
                    || cloudDiskFile.getFileId() == null || cloudDiskFile.getFileId().trim().isEmpty()) {
                throw new IllegalArgumentException("driveId and fileId are required for every metadata record");
            }
        }
        if (!isSyncUniqueIndexReady()) {
            throw new IllegalArgumentException("Required unique index (drive_id,file_id) is missing; run sync index migration");
        }
        cloudDiskFileDAO.batchUpsert(cloudDiskFiles);
        // MySQL 的更新行数与输入条数可能不同，因此按已成功处理的输入条数确认。
        return cloudDiskFiles.size();
    }

    @Override
    public SyncBootstrapData getSyncBootstrap(String username, String driveId, List<Integer> userIds) {
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("username is required");
        }
        if (driveId == null || driveId.trim().isEmpty()) {
            throw new IllegalArgumentException("driveId is required");
        }
        List<Integer> safeUserIds = userIds == null ? Collections.<Integer>emptyList() : userIds;
        if (safeUserIds.size() > 2000) {
            throw new IllegalArgumentException("Too many userIds in one bootstrap request");
        }

        AdminUserDO adminUser = adminUserDAO.getAdminUserByUsername(username);
        if (adminUser == null) {
            throw new IllegalArgumentException("Admin user not found");
        }
        adminUser.setPassword(null);
        adminUser.setSessionId(null);
        AdviserDO adviser = adminUser.getAdviserId() == null
                ? null
                : adviserDAO.getAdviserById(adminUser.getAdviserId());
        OfficialDO official = adminUser.getOfficialId() == null
                ? null
                : officialDAO.getOfficialById(adminUser.getOfficialId());
        List<UserDO> loadedUsers = safeUserIds.isEmpty()
                ? Collections.<UserDO>emptyList()
                : userDAO.listByIds(safeUserIds);
        List<UserDO> users = new ArrayList<UserDO>();
        if (loadedUsers != null) {
            for (UserDO loadedUser : loadedUsers) {
                UserDO syncUser = new UserDO();
                syncUser.setId(loadedUser.getId());
                syncUser.setName(loadedUser.getName());
                users.add(syncUser);
            }
        }
        List<CloudDiskFile> cloudDiskFiles = safeUserIds.isEmpty()
                ? Collections.<CloudDiskFile>emptyList() : cloudDiskFileDAO.listForSync(driveId, safeUserIds);

        return SyncBootstrapData.builder()
                .adminUser(adminUser)
                .adviser(adviser)
                .official(official)
                .users(users)
                .cloudDiskFiles(cloudDiskFiles)
                .build();
    }

    @Override
    public CloudDiskFile getCloudDiskFileById(Integer id, Integer adviserId, String parentFileId, String fileId, String folderName, Integer userId) {
        return cloudDiskFileDAO.getById(id, parentFileId, fileId, folderName, userId);
    }

    @Override
    // 单次请求中先读版本再读明细，使用同一快照；各个分页请求分别开启事务。
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SyncBootstrapData getSyncBootstrapPage(SyncBootstrapRequest request) {
        if (request == null || request.getDriveId() == null || request.getDriveId().trim().isEmpty()) {
            throw new IllegalArgumentException("driveId is required");
        }
        List<Integer> ids = request.getUserIds() == null ? Collections.<Integer>emptyList() : request.getUserIds();
        if (ids.size() > 200 || ids.contains(null)) {
            throw new IllegalArgumentException("At most 200 valid userIds per page request");
        }
        for (Integer id : ids) {
            if (id <= 0) throw new IllegalArgumentException("userId must be positive");
        }
        int afterId = request.getAfterId() == null ? 0 : request.getAfterId();
        int pageSize = request.getPageSize() == null ? 1000 : request.getPageSize();
        if (afterId < 0 || pageSize < 1 || pageSize > 1000) {
            throw new IllegalArgumentException("afterId >= 0 and pageSize between 1 and 1000 required");
        }
        SyncBootstrapData result = new SyncBootstrapData();
        if (!Boolean.FALSE.equals(request.getIncludeContext())) {
            // 仅第一页读取账号及客户名称，空文件范围避免触发旧接口的文件全量查询。
            result = getSyncBootstrap(request.getUsername(), request.getDriveId(), Collections.<Integer>emptyList());
            if (!ids.isEmpty()) result.setUsers(userDAO.listNamesForSync(ids));
            result.setMetadataUpsertReady(isSyncUniqueIndexReady());
        }
        result.setProtocolVersion(2);
        // 非 null 的版本对象表示客户端支持增量，首次传空对象以获取全量基线版本。
        // 全量后续页不更新初始版本，保证分页期间的新变化仍可由下一次增量获取。
        if (afterId == 0 && !ids.isEmpty() && request.getSyncVersions() != null
                && deltaTablesReady() && readDelta(request, ids, pageSize, result)) return result;
        List<CloudDiskFile> rows = ids.isEmpty() ? Collections.<CloudDiskFile>emptyList()
                : cloudDiskFileDAO.listForSyncPage(request.getDriveId(), ids, afterId, pageSize + 1);
        // 比页大小多查一条判断是否还有下一页，省去额外 COUNT 查询。
        boolean complete = rows.size() <= pageSize;
        List<CloudDiskFile> page = complete ? rows : new ArrayList<CloudDiskFile>(rows.subList(0, pageSize));
        result.setCloudDiskFiles(page);
        result.setComplete(complete);
        result.setNextId(page.isEmpty() ? afterId : page.get(page.size() - 1).getId());
        return result;
    }

    @Value("${cloud.sync.delta.enabled:true}")
    private boolean deltaEnabled = true;
    private boolean deltaReady;
    private long checkedDeltaAt;

    /** 关闭开关或未完成建表时走原全量分页，表存在性检查缓存 60 秒。 */
    private synchronized boolean deltaTablesReady() {
        if (!deltaEnabled) return false;
        if (System.currentTimeMillis() - checkedDeltaAt >= 60000L) {
            deltaReady = cloudDiskFileDAO.countSyncDeltaTables() == 3;
            checkedDeltaAt = System.currentTimeMillis();
        }
        return deltaReady;
    }

    /**
     * 检查并生成增量响应。返回 false 时外层继续全量分页，保留已捕获的基线版本。
     * 只有实际返回的客户变化才推进对应游标，分页失败不会跳过未返回的记录。
     */
    private boolean readDelta(SyncBootstrapRequest request, List<Integer> ids, int pageSize, SyncBootstrapData result) {
        List<SyncHead> heads = cloudDiskFileDAO.listSyncHeads(request.getDriveId(), ids);
        if (heads.isEmpty()) return false; // 未发布 epoch，可能正在升级或已停用增量。
        String epoch = heads.get(0).getEpoch();
        Map<Integer, Long> current = new LinkedHashMap<>();
        // 安装前已有文件可能没有变化记录，对这些客户仍返回版本 0。
        for (Integer id : ids) current.put(id, 0L);
        for (SyncHead head : heads) {
            if (head.getUserId() != null) current.put(head.getUserId(), head.getRevision());
        }
        result.setSyncEpoch(epoch);
        result.setSyncVersions(current);
        result.setIncremental(false);
        Map<Integer, Long> previous = request.getSyncVersions();
        if (!epoch.equals(request.getSyncEpoch()) || !current.keySet().equals(previous.keySet())) return false;

        // 只查询版本落后的客户，全部一致时直接返回空数组，不查文件明细。
        List<SyncHead> cursors = new ArrayList<>();
        for (Map.Entry<Integer, Long> entry : current.entrySet()) {
            Long last = previous.get(entry.getKey());
            if (last == null || last < 0 || last > entry.getValue()) return false;
            if (last < entry.getValue()) {
                SyncHead cursor = new SyncHead();
                cursor.setUserId(entry.getKey());
                cursor.setRevision(last);
                cursors.add(cursor);
            }
        }
        List<SyncChange> changes = cursors.isEmpty() ? Collections.<SyncChange>emptyList()
                : cloudDiskFileDAO.listSyncChanges(request.getDriveId(), cursors, pageSize + 1);
        boolean complete = changes.size() <= pageSize;
        Map<Integer, Long> emitted = new LinkedHashMap<>(previous);
        List<CloudDiskFile> rows = new ArrayList<>();
        for (SyncChange change : changes) {
            if (rows.size() == pageSize) break;
            rows.add(change);
            emitted.put(change.getUserId(), change.getRevision());
        }
        // 最后一页必须追到本次快照中的最新版本，记录缺失时退回全量以修复缓存。
        if (complete && !current.equals(emitted)) return false;
        result.setSyncVersions(emitted);
        result.setIncremental(true);
        result.setCloudDiskFiles(rows);
        result.setComplete(complete);
        result.setNextId(0);
        return true;
    }

    @Override
    /** 批量精确查询，成功返回空数组才表示目标不存在，最大 300 个路径。 */
    public List<CloudDiskFile> lookupSyncFiles(SyncLookupRequest request) {
        if (request == null || request.getDriveId() == null || request.getDriveId().trim().isEmpty()
                || request.getKeys() == null || request.getKeys().isEmpty() || request.getKeys().size() > 300) {
            throw new IllegalArgumentException("driveId and 1 to 300 lookup keys are required");
        }
        for (SyncLookupRequest.Key key : request.getKeys()) {
            if (key == null || key.getUserId() == null || key.getUserId() <= 0
                    || key.getRelativePath() == null || !key.getRelativePath().startsWith("/root/")
                    || key.getRelativePath().length() > 4096) {
                throw new IllegalArgumentException("Every lookup key requires a userId and /root/ relativePath");
            }
        }
        return cloudDiskFileDAO.lookupForSync(request.getDriveId(), request.getKeys());
    }

    @Override
    public Integer updateCloudDiskFile(String id, String isDelete, String applicantId, String adviserId, String name,
                                       String type, String shareLink, String parentFileId, String domainId, String driveId,
                                       String fileId, String officialId, String userId, String operator, String relativePath, String fileSize, String downloadUrl, String hashCode, String oldRelativePath, String oldPart) {
        CloudDiskFile cloudDiskFile = new CloudDiskFile();
        if (id != null && !"null".equals(id)) {
            cloudDiskFile.setId(Integer.valueOf(id));
        }
        if (isDelete != null && !"null".equals(isDelete)) {
            cloudDiskFile.setIsDelete("0".equals(isDelete) ? 0 : 1);
        }
        if (applicantId != null && !"null".equals(applicantId)) {
            cloudDiskFile.setApplicantId(Integer.valueOf(applicantId));
        }
        if (adviserId != null && !"null".equals(adviserId)) {
            cloudDiskFile.setAdviserId(Integer.valueOf(adviserId));
        }
        if (name != null && !"null".equals(name)) {
            cloudDiskFile.setName(name);
        }
        if (type != null && !"null".equals(type)) {
            cloudDiskFile.setType(type);
        }
        if (shareLink != null && !"null".equals(shareLink)) {
            cloudDiskFile.setShareLink(shareLink);
        }
        if (parentFileId != null && !"null".equals(parentFileId)) {
            cloudDiskFile.setParentFileId(parentFileId);
        }
        if (domainId != null && !"null".equals(domainId)) {
            cloudDiskFile.setDomainId(domainId);
        }
        if (driveId != null && !"null".equals(driveId)) {
            cloudDiskFile.setDriveId(driveId);
        }
        if (fileId != null && !"null".equals(fileId)) {
            cloudDiskFile.setFileId(fileId);
        }
        if (officialId != null && !"null".equals(officialId)) {
            cloudDiskFile.setOfficialId(Integer.valueOf(officialId));
        }
        if (userId != null && !"null".equals(userId)) {
            cloudDiskFile.setUserId(Integer.valueOf(userId));
        }
        if (operator != null && !"null".equals(operator)) {
            cloudDiskFile.setOperator(operator);
        }
        if (relativePath != null && !"null".equals(relativePath)) {
            cloudDiskFile.setRelativePath(relativePath);
        }
        if (fileSize != null && !"null".equals(fileSize)) {
            cloudDiskFile.setFileSize(Long.parseLong(fileSize));
        }
        if (downloadUrl != null && !"null".equals(downloadUrl)) {
            cloudDiskFile.setDownloadUrl(downloadUrl);
        }
        if (hashCode != null && !"null".equals(hashCode)) {
            cloudDiskFile.setHashCode(hashCode);
        }
        int update = cloudDiskFileDAO.update(cloudDiskFile);
        if (update > 0 && "folder".equalsIgnoreCase(cloudDiskFile.getType()) && cloudDiskFile.getIsDelete() == 1) {
            List<CloudDiskFile> cloudDiskFileList1 = cloudDiskFileDAO.listByRelativePath(cloudDiskFile.getRelativePath());
            if (cloudDiskFileList1 != null && !cloudDiskFileList1.isEmpty()) {
                for (CloudDiskFile cloudDiskFile1 : cloudDiskFileList1) {
                    cloudDiskFile1.setIsDelete(1);
                    cloudDiskFileDAO.update(cloudDiskFile1);
                }
            }
        }
        if (update > 0 && "folder".equalsIgnoreCase(cloudDiskFile.getType())) {
            List<CloudDiskFile> cloudDiskFileList1 = cloudDiskFileDAO.listByRelativePath(oldRelativePath);
            if (CollectionUtils.isNotEmpty(cloudDiskFileList1)) {
                for (CloudDiskFile diskFile : cloudDiskFileList1) {
                    String relativePath2 = diskFile.getRelativePath();
                    if (relativePath2.contains(oldPart)) {
                        String s1 = relativePath2.replaceAll("(?<=/)" + Pattern.quote(oldPart) + "(?=/|$)", cloudDiskFile.getName());
                        diskFile.setRelativePath(s1);
                        cloudDiskFileDAO.update(diskFile);
                    }
                }
            }
        }
        return update;
    }

    @Override
    public List<CloudDiskFile> listCloudDiskFile(String parentFileId, Integer id, String name, Integer applicantId, Integer userId) {
        return cloudDiskFileDAO.listByParentFileId(id, parentFileId, name, applicantId, userId, 0, 100);
    }

    @Override
    public UserDO getUserByName(String name, String id) {
        return userDAO.getUserByName(name, Integer.valueOf(id));
    }

    @Override
    public AdviserDO getAdviserById(Integer id) {
        return adviserDAO.getAdviserById(id);
    }

    @Override
    public OfficialDO getOfficialById(Integer id) {
        return officialDAO.getOfficialById(id);
    }

    @Override
    public AdminUserDO getAdminuserByUserName(String username) {
        return adminUserDAO.getAdminUserByUsername(username);
    }

    @Override
    /** 保持顾问或文案的客户归属规则，仅查询创建目录所需的客户 ID 与姓名。 */
    public List<String> getUserData(Integer adminUserId) {
        if (adminUserId == null || adminUserId <= 0) {
            throw new IllegalArgumentException("adminUserId必须为正整数");
        }
        AdminUserDO adminUser = adminUserDAO.getAdminUserById(adminUserId);
        if (adminUser == null) {
            throw new IllegalArgumentException("管理员不存在");
        }

        String roles = adminUser.getApList() == null
                ? "" : adminUser.getApList().toUpperCase(Locale.ENGLISH);
        List<Integer> userIds;
        if (roles.contains("GW")) {
            if (adminUser.getAdviserId() == null || adminUser.getAdviserId() <= 0) {
                throw new IllegalArgumentException("该管理员未关联顾问信息");
            }
            userIds = serviceOrderDAO.listDistinctUserIdsByAdviserId(adminUser.getAdviserId());
        } else if (roles.contains("WA")) {
            if (adminUser.getOfficialId() == null || adminUser.getOfficialId() <= 0) {
                throw new IllegalArgumentException("该管理员未关联文案信息");
            }
            userIds = serviceOrderDAO.listDistinctUserIdsByOfficialId(adminUser.getOfficialId());
        } else {
            throw new IllegalArgumentException("仅支持查询顾问或文案关联的用户");
        }

        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<UserDO> users = userDAO.listNamesForSync(userIds);
        if (users == null || users.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<String>(users.size());
        for (UserDO user : users) {
            if (user != null) {
                String name = user.getName() == null ? "" : user.getName();
                result.add(name + "@" + user.getId());
            }
        }
        return result;
    }

    @Override
    public CloudDiskFile getCloudDisk(String relativePath) {
        return cloudDiskFileDAO.getCloudDisk(relativePath);
    }

    @Override
    public List<CloudDiskFile> listByRelativePath(String relativePath) {
        return cloudDiskFileDAO.listByRelativePath(relativePath);
    }
}
