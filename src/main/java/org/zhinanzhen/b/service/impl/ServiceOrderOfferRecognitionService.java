package org.zhinanzhen.b.service.impl;

import java.io.IOException;
import java.net.URI;
import java.util.*;
import javax.annotation.Resource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.zhinanzhen.b.dao.ServiceOrderOfferRecognitionDAO;
import org.zhinanzhen.b.dao.pojo.ServiceOrderOfferRecognitionDO;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.b.service.pojo.ServiceOrderOfferRecognitionDTO;

@Service
public class ServiceOrderOfferRecognitionService {
    private static final String DIRECTORY = "/uploads/visa_voucher_image_url/";
    private final ObjectMapper json = new ObjectMapper();
    @Resource private ServiceOrderOfferRecognitionDAO records;
    public long create(String path, String filename, int adminUserId) {
        if (adminUserId <= 0) throw new IllegalArgumentException("上传用户ID无效，请重新登录。");
        ServiceOrderOfferRecognitionDO record = new ServiceOrderOfferRecognitionDO();
        record.setFilePath(normalizePath(path));
        record.setFileName(originalFilename(filename));
        record.setUploadAdminUserId(adminUserId);
        if (records.add(record) <= 0 || record.getId() == null)
            throw new IllegalStateException("Offer识别记录保存失败。");
        return record.getId();
    }

    /** Updating an existing row cannot resurrect a record deleted during recognition. */
    public void complete(long id, ObjectNode fields, String status, String error) {
        if (!Arrays.asList("SUCCESS", "FAILED", "SKIPPED").contains(status))
            throw new IllegalArgumentException("Offer识别状态无效。");
        if ("SUCCESS".equals(status) && fields == null)
            throw new IllegalArgumentException("成功的Offer识别结果不能为空。");
        records.complete(id, status, fields == null ? null : fields.toString(),
                error == null ? null : error.substring(0, Math.min(error.length(), 1000)));
    }

    public int deleteByPath(String path) {
        return records.deleteByFilePath(normalizePath(path));
    }

    public static String normalizePath(String path) {
        if (path == null || path.trim().isEmpty()) throw new IllegalArgumentException("文件路径不能为空。");
        String normalized = path.trim().replace('\\', '/');
        if (normalized.startsWith("http://") || normalized.startsWith("https://"))
            normalized = URI.create(normalized).getRawPath();
        if (normalized.startsWith("/data/")) normalized = normalized.substring(5);
        if (!normalized.startsWith(DIRECTORY) || normalized.length() > 512
                || normalized.substring(DIRECTORY.length()).isEmpty()
                || normalized.substring(DIRECTORY.length()).contains("/")
                || normalized.contains("..") || normalized.contains("%") || normalized.contains("?")
                || normalized.contains("#"))
            throw new IllegalArgumentException("Offer文件路径无效。");
        return normalized;
    }

    private String originalFilename(String name) {
        if (name == null) throw new IllegalArgumentException("文件名不能为空。");
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        if (name.trim().isEmpty() || name.length() > 255)
            throw new IllegalArgumentException("文件名为空或超过255个字符。");
        return name;
    }

    /** One batch query matches saved Offer URLs for roots and nested orders. */
    public void attach(List<ServiceOrderDTO> roots) {
        List<ServiceOrderDTO> targets = new ArrayList<>();
        collect(roots, targets, identitySet());
        Set<String> allPaths = new LinkedHashSet<>();
        for (ServiceOrderDTO order : targets) {
            order.setOfferRecognitions(new ArrayList<>());
            allPaths.addAll(ownPaths(order));
        }
        if (allPaths.isEmpty()) return;
        List<ServiceOrderOfferRecognitionDO> found = records.listByFilePaths(new ArrayList<>(allPaths));
        if (found == null || found.isEmpty()) return;
        List<ServiceOrderOfferRecognitionDTO> results = new ArrayList<>();
        for (ServiceOrderOfferRecognitionDO record : found) results.add(toDTO(record));
        for (ServiceOrderDTO order : targets) {
            // A management order also exposes the records attached to its returned suborders.
            List<ServiceOrderDTO> related = new ArrayList<>();
            collect(Collections.singletonList(order), related, identitySet());
            Set<String> paths = new LinkedHashSet<>();
            for (ServiceOrderDTO sub : related) paths.addAll(ownPaths(sub));
            for (ServiceOrderOfferRecognitionDTO record : results)
                if (paths.contains(record.getFilePath())) order.getOfferRecognitions().add(record);
        }
    }

    private Set<ServiceOrderDTO> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<ServiceOrderDTO, Boolean>());
    }

    private Set<String> ownPaths(ServiceOrderDTO order) {
        Set<String> paths = new LinkedHashSet<>();
        addPaths(paths, order.getOfferUrl());
        if (order.getOfferUrls() != null) for (String path : order.getOfferUrls()) addPaths(paths, path);
        addPaths(paths, order.getVisaVoucherImageUrl());
        return paths;
    }

    private void addPaths(Set<String> paths, String value) {
        if (value == null) return;
        for (String path : value.split(",")) {
            try { paths.add(normalizePath(path)); }
            catch (IllegalArgumentException ignored) { /* Older URLs outside this upload directory have no record. */ }
        }
    }

    private void collect(List<ServiceOrderDTO> orders, List<ServiceOrderDTO> target, Set<ServiceOrderDTO> visited) {
        if (orders == null) return;
        for (ServiceOrderDTO order : orders) if (order != null && visited.add(order)) {
            target.add(order);
            collect(order.getSubServiceOrders(), target, visited);
        }
    }

    private ServiceOrderOfferRecognitionDTO toDTO(ServiceOrderOfferRecognitionDO record) {
        ServiceOrderOfferRecognitionDTO dto = new ServiceOrderOfferRecognitionDTO();
        BeanUtils.copyProperties(record, dto);
        if (record.getOfferFieldsJson() != null) {
            try { dto.setOfferFields(json.readTree(record.getOfferFieldsJson())); }
            catch (IOException e) { throw new IllegalStateException("Offer识别JSON记录损坏: " + record.getId(), e); }
        }
        return dto;
    }
}
