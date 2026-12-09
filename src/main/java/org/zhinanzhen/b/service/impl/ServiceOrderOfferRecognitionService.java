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
    /** The unique order key atomically replaces the previous upload and its recognition result. */
    public void saveUpload(int serviceOrderId, String path, String filename, int adminUserId) {
        if (serviceOrderId <= 0) throw new IllegalArgumentException("服务订单ID无效。");
        if (adminUserId <= 0) throw new IllegalArgumentException("上传用户ID无效，请重新登录。");
        ServiceOrderOfferRecognitionDO record = new ServiceOrderOfferRecognitionDO();
        record.setServiceOrderId(serviceOrderId);
        record.setFilePath(normalizePath(path));
        record.setFileName(originalFilename(filename));
        record.setUploadAdminUserId(adminUserId);
        records.upsert(record);
    }

    /** An older AI response cannot overwrite a newer upload or resurrect a deleted record. */
    public void complete(int serviceOrderId, String path, ObjectNode fields, String status, String error) {
        if (!Arrays.asList("SUCCESS", "FAILED", "SKIPPED").contains(status))
            throw new IllegalArgumentException("Offer识别状态无效。");
        if ("SUCCESS".equals(status) && fields == null)
            throw new IllegalArgumentException("成功的Offer识别结果不能为空。");
        records.complete(serviceOrderId, normalizePath(path), status, fields == null ? null : fields.toString(),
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

    /** Match orders in one batch; old rows without an order ID still match their saved paths. */
    public void attach(List<ServiceOrderDTO> roots) {
        List<ServiceOrderDTO> targets = new ArrayList<>();
        collect(roots, targets, identitySet());
        Set<String> allPaths = new LinkedHashSet<>();
        Set<Integer> allOrderIds = new LinkedHashSet<>();
        for (ServiceOrderDTO order : targets) {
            order.setOfferRecognitions(new ArrayList<>());
            allPaths.addAll(ownPaths(order));
            if (order.getId() > 0) allOrderIds.add(order.getId());
        }
        if (allPaths.isEmpty() && allOrderIds.isEmpty()) return;
        List<ServiceOrderOfferRecognitionDO> found = records.listByOrderIdsAndFilePaths(
                new ArrayList<>(allOrderIds), new ArrayList<>(allPaths));
        if (found == null || found.isEmpty()) return;
        List<ServiceOrderOfferRecognitionDTO> results = new ArrayList<>();
        Map<Integer, ServiceOrderOfferRecognitionDTO> byOrder = new HashMap<>();
        Map<String, ServiceOrderOfferRecognitionDTO> legacyByPath = new HashMap<>();
        for (ServiceOrderOfferRecognitionDO record : found) {
            ServiceOrderOfferRecognitionDTO dto = toDTO(record);
            results.add(dto);
            if (dto.getServiceOrderId() != null) byOrder.put(dto.getServiceOrderId(), dto);
            else legacyByPath.put(dto.getFilePath(), dto);
        }
        for (ServiceOrderDTO order : targets) {
            // A management order also exposes the records attached to its returned suborders.
            List<ServiceOrderDTO> related = new ArrayList<>();
            collect(Collections.singletonList(order), related, identitySet());
            Set<Long> recordIds = new HashSet<>();
            for (ServiceOrderDTO sub : related) {
                ServiceOrderOfferRecognitionDTO current = byOrder.get(sub.getId());
                if (current != null) recordIds.add(current.getId());
                else for (String path : ownPaths(sub)) {
                    ServiceOrderOfferRecognitionDTO legacy = legacyByPath.get(path);
                    if (legacy != null) recordIds.add(legacy.getId());
                }
            }
            for (ServiceOrderOfferRecognitionDTO record : results)
                if (recordIds.contains(record.getId())) order.getOfferRecognitions().add(record);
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
