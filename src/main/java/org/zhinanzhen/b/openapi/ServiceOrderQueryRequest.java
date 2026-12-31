package org.zhinanzhen.b.openapi;

import lombok.Data;

/**
 * 对外服务订单查询参数，保留原 /serviceOrder/list 接口的主要查询条件。
 * pageNum 从 0 开始，pageSize 最大为 200。
 */
@Data
public class ServiceOrderQueryRequest {

    private Integer id;
    private String type;
    private String state;
    private String startMaraApprovalDate;
    private String endMaraApprovalDate;
    private String startOfficialApprovalDate;
    private String endOfficialApprovalDate;
    private String startReadcommittedDate;
    private String endReadcommittedDate;
    private String startFinishDate;
    private String endFinishDate;
    private Integer adviserRegionId;
    private Integer officialRegionId;
    private Integer userId;
    private String userName;
    private String applicantName;
    private Integer maraId;
    private Integer adviserId;
    private Integer officialId;
    private Integer serviceId;
    private Boolean isSettle;
    private Integer courseId;
    private Integer pageNum;
    private Integer pageSize;
    private String sorter;
}
