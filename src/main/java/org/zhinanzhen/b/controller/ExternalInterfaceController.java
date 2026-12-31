package org.zhinanzhen.b.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.zhinanzhen.b.dao.pojo.OfficialDO;
import org.zhinanzhen.b.service.ExternalInterfaceService;
import org.zhinanzhen.b.service.pojo.CloudDiskFile;
import org.zhinanzhen.b.service.pojo.SyncBootstrapData;
import org.zhinanzhen.b.service.pojo.SyncBootstrapRequest;
import org.zhinanzhen.b.service.pojo.SyncLookupRequest;
import org.zhinanzhen.tb.controller.BaseController;
import org.zhinanzhen.tb.controller.ListResponse;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.dao.pojo.UserDO;

import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

@Controller
@CrossOrigin(origins = "*", maxAge = 3600)
@RequestMapping("/externalInterface")
public class ExternalInterfaceController extends BaseController {

    @Autowired
    private ExternalInterfaceService externalInterfaceService;


    @RequestMapping(value = "/addCloudDiskFile", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> addCloudDiskFile(@RequestParam(value = "applicantId", required = false) String applicantId,
                                              @RequestParam(value = "adviserId", required = false) String adviserId,
                                              @RequestParam(value = "name", required = false) String name, @RequestParam(value = "type", required = false) String type,
                                              @RequestParam(value = "shareLink", required = false) String shareLink, @RequestParam(value = "parentFileId", required = false) String parentFileId,
                                              @RequestParam(value = "domainId", required = false) String domainId, @RequestParam(value = "driveId", required = false) String driveId,
                                              @RequestParam(value = "fileId", required = false) String fileId, @RequestParam(value = "officialId", required = false) String officialId,
                                              @RequestParam(value = "userId", required = false) String userId, @RequestParam(value = "operator", required = false) String operator,
                                              @RequestParam(value = "relativePath", required = false) String relativePath, @RequestParam(value = "fileSize", required = false) String fileSize,
                                              @RequestParam(value = "hashCode", required = false) String hashCode,
                                              @RequestParam(value = "downloadUrl", required = false) String downloadUrl, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            Integer id = externalInterfaceService.addCloudDiskFile(applicantId, adviserId, name, type, shareLink, parentFileId, domainId, driveId, fileId, officialId, userId, operator, relativePath, fileSize, downloadUrl, hashCode);
            return new Response<Integer>(0, "添加成功", id);
        } catch (Exception e) {
            return new Response<Integer>(1, "添加失败:" + e.getMessage(), 1);
        }
    }

    /** 客户端持久化队列的整批写入入口，只有成功处理整批才返回确认数量。 */
    @RequestMapping(value = "/batchUpsertCloudDiskFiles", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> batchUpsertCloudDiskFiles(@RequestBody List<CloudDiskFile> cloudDiskFiles,
                                                        HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            Integer processed = externalInterfaceService.batchUpsertCloudDiskFiles(cloudDiskFiles);
            return new Response<Integer>(0, "Batch upsert succeeded", processed);
        } catch (PessimisticLockingFailureException e) {
            // 服务事务已回滚，返回 429 和等待时间，让客户端稍后重试同一幂等批次。
            response.setStatus(429);
            response.setHeader("Retry-After", "2");
            return new Response<Integer>(429, "Metadata busy, retry later", 0);
        } catch (IllegalArgumentException e) {
            return new Response<Integer>(1, e.getMessage(), 0);
        } catch (Exception e) {
            return new Response<Integer>(1, "Batch upsert failed: " + e.getMessage(), 0);
        }
    }

    /** 协议 2 统一支持全量和增量，旧请求保留原入口，账号以已登录会话为准。 */
    @RequestMapping(value = "/syncBootstrap", method = RequestMethod.POST)
    @ResponseBody
    public Response<SyncBootstrapData> syncBootstrap(@RequestBody SyncBootstrapRequest request,
                                                     HttpServletRequest httpRequest,
                                                     HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            SyncBootstrapData data;
            if (Integer.valueOf(2).equals(request.getProtocolVersion())) {
                AdminUserLoginInfo login = getAdminUserLoginInfo(httpRequest);
                if (login == null) return new Response<SyncBootstrapData>(2, "未登录", null);
                request.setUsername(login.getUsername());
                data = externalInterfaceService.getSyncBootstrapPage(request);
            } else {
                data = externalInterfaceService.getSyncBootstrap(
                        request.getUsername(), request.getDriveId(), request.getUserIds());
            }
            return new Response<SyncBootstrapData>(0, "Sync bootstrap loaded", data);
        } catch (IllegalArgumentException e) {
            return new Response<SyncBootstrapData>(1, e.getMessage(), null);
        } catch (Exception e) {
            return new Response<SyncBootstrapData>(1, "Sync bootstrap failed: " + e.getMessage(), null);
        }
    }

    /** 上传前对未知路径集中确认，校验登录后交给服务层检查范围及批量大小。 */
    @RequestMapping(value = "/syncLookup", method = RequestMethod.POST)
    @ResponseBody
    public Response<List<CloudDiskFile>> syncLookup(@RequestBody SyncLookupRequest request,
                                                   HttpServletRequest httpRequest) {
        if (getAdminUserLoginInfo(httpRequest) == null) {
            return new Response<List<CloudDiskFile>>(2, "未登录", null);
        }
        try {
            return new Response<List<CloudDiskFile>>(0, "Lookup succeeded",
                    externalInterfaceService.lookupSyncFiles(request));
        } catch (IllegalArgumentException e) {
            return new Response<List<CloudDiskFile>>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getCloudDiskFileById", method = RequestMethod.GET)
    @ResponseBody
    public Response<CloudDiskFile> getCloudDiskFileById(@RequestParam(value = "id", required = false) Integer id,
                                              @RequestParam(value = "adviserId", required = false) Integer adviserId,
                                              @RequestParam(value = "parentFileId", required = false) String parentFileId,
                                              @RequestParam(value = "userId", required = false) Integer userId,
                                              @RequestParam(value = "fileId", required = false) String fileId, @RequestParam(value = "folderName", required = false) String folderName,
                                              HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            CloudDiskFile cloudDiskFile = externalInterfaceService.getCloudDiskFileById(id, adviserId, parentFileId, fileId, folderName, userId);
            return new Response<CloudDiskFile>(0, "获取成功", cloudDiskFile);
        } catch (Exception e) {
            return new Response<CloudDiskFile>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/updateCloudDiskFile", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateCloudDiskFile(@RequestParam(value = "id", required = false) String id, @RequestParam(value = "applicantId", required = false) String applicantId,
                                                 @RequestParam(value = "adviserId", required = false) String adviserId, @RequestParam(value = "isDelete", required = false) String isDelete,
                                                 @RequestParam(value = "name", required = false) String name, @RequestParam(value = "type", required = false) String type,
                                                 @RequestParam(value = "shareLink", required = false) String shareLink, @RequestParam(value = "parentFileId", required = false) String parentFileId,
                                                 @RequestParam(value = "domainId", required = false) String domainId, @RequestParam(value = "driveId", required = false) String driveId,
                                                 @RequestParam(value = "fileId", required = false) String fileId, @RequestParam(value = "officialId", required = false) String officialId,
                                                 @RequestParam(value = "userId", required = false) String userId, @RequestParam(value = "operator", required = false) String operator,
                                                 @RequestParam(value = "relativePath", required = false) String relativePath, @RequestParam(value = "fileSize", required = false) String fileSize,
                                                 @RequestParam(value = "downloadUrl", required = false) String downloadUrl, @RequestParam(value = "hashCode", required = false) String hashCode,
                                                 @RequestParam(value = "oldRelativePath", required = false) String oldRelativePath, @RequestParam(value = "oldPart", required = false) String oldPart,
                                                 HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            Integer idT = externalInterfaceService.updateCloudDiskFile(id, isDelete, applicantId, adviserId, name, type, shareLink,
                    parentFileId, domainId, driveId, fileId, officialId, userId, operator, relativePath, fileSize, downloadUrl, hashCode, oldRelativePath, oldPart);
            return new Response<Integer>(0, "更新成功", idT);
        } catch (Exception e) {
            return new Response<Integer>(1, "更新失败:" + e.getMessage(), 1);
        }
    }

    @RequestMapping(value = "/listCloudDiskFile", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse<List<CloudDiskFile>> listCloudDiskFile(@RequestParam(value = "parentFileId", required = false) String parentFileId, @RequestParam(value = "id", required = false) Integer id,
                                                 @RequestParam(value = "name", required = false) String name, @RequestParam(value = "applicantId", required = false) Integer applicantId,
                                                 @RequestParam(value = "userId", required = false) Integer userId, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            List<CloudDiskFile> cloudDiskFileList = externalInterfaceService.listCloudDiskFile(parentFileId, id, name, applicantId, userId);
            return new ListResponse<List<CloudDiskFile>>(true, cloudDiskFileList.size(), cloudDiskFileList.size(), cloudDiskFileList, "获取成功");
        } catch (Exception e) {
            return new ListResponse<List<CloudDiskFile>>(false, 0, 0, null, e.getMessage());
        }
    }

    @RequestMapping(value = "/getUserData", method = RequestMethod.GET)
    @ResponseBody
    public Response<List<String>> getUserData(@RequestParam(value = "adminUserId") Integer adminUserId,
                                              HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            return new Response<List<String>>(0, "获取成功", externalInterfaceService.getUserData(adminUserId));
        } catch (Exception e) {
            return new Response<List<String>>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getUserByName", method = RequestMethod.GET)
    @ResponseBody
    public Response<UserDO> getUserByName(@RequestParam(value = "name", required = false) String name, @RequestParam(value = "id", required = false) String id,
                                          HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            UserDO userDO = externalInterfaceService.getUserByName(name, id);
            return new Response<UserDO>(0, "获取成功", userDO);
        } catch (Exception e) {
            return new Response<UserDO>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getAdviserById", method = RequestMethod.GET)
    @ResponseBody
    public Response<AdviserDO> getAdviserById(@RequestParam(value = "id", required = false) Integer id, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            AdviserDO adviserDO = externalInterfaceService.getAdviserById(id);
            return new Response<AdviserDO>(0, "获取成功", adviserDO);
        } catch (Exception e) {
            return new Response<AdviserDO>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getOfficialById", method = RequestMethod.GET)
    @ResponseBody
    public Response<OfficialDO> getOfficialById(@RequestParam(value = "id", required = false) Integer id, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            OfficialDO officialDO = externalInterfaceService.getOfficialById(id);
            return new Response<OfficialDO>(0, "获取成功", officialDO);
        } catch (Exception e) {
            return new Response<OfficialDO>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getAdminuserByUserName", method = RequestMethod.GET)
    @ResponseBody
    public Response<AdminUserDO> getAdminuserByUserName(@RequestParam(value = "username", required = false) String username, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            AdminUserDO adminUserDO = externalInterfaceService.getAdminuserByUserName(username);
            return new Response<AdminUserDO>(0, "获取成功", adminUserDO);
        } catch (Exception e) {
            return new Response<AdminUserDO>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getCloudDisk", method = RequestMethod.GET)
    @ResponseBody
    public Response<CloudDiskFile> getCloudDisk(@RequestParam(value = "relativePath", required = false) String relativePath, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            CloudDiskFile cloudDiskFile = externalInterfaceService.getCloudDisk(relativePath);
            return new Response<CloudDiskFile>(0, "获取成功", cloudDiskFile);
        } catch (Exception e) {
            return new Response<CloudDiskFile>(1, "获取失败:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/listByRelativePath", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse<List<CloudDiskFile>> listByRelativePath(@RequestParam(value = "relativePath", required = false) String relativePath, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            List<CloudDiskFile> cloudDiskFileList = externalInterfaceService.listByRelativePath(relativePath);
            return new ListResponse<List<CloudDiskFile>>(true, cloudDiskFileList.size(), cloudDiskFileList.size(), cloudDiskFileList, "获取成功");
        } catch (Exception e) {
            return new ListResponse<List<CloudDiskFile>>(false, 0, 0, null, e.getMessage());
        }
    }


}
