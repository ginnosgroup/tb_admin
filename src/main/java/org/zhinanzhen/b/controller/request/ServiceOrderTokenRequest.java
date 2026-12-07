package org.zhinanzhen.b.controller.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/** /serviceOrder/operateByToken 的请求：GET 使用 query.* / update.*，POST 使用 JSON 对象。 */
@Getter
@Setter
@ToString(exclude = "token")
public class ServiceOrderTokenRequest {
    private String token;
    private String action;
    private Query query;
    private Update update;

    @JsonAnySetter
    public void rejectUnknownParameter(String name, Object value) {
        throw new IllegalArgumentException("不支持的参数：" + name + "，业务参数必须放入query或update对象。");
    }

    public abstract static class Parameters {
        @JsonAnySetter
        public void rejectUnknownParameter(String name, Object value) {
            throw new IllegalArgumentException("当前操作不支持参数：" + name);
        }
    }

    @Getter
    @Setter
    @ToString
    public static class Query extends Parameters {
        private Integer id;
        private String type;
        private String state;
        private String auditingState;
        private String reviewState;
        private String urgentState;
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
        private Integer officialTagId;
        private Boolean isNotApproved;
        private Integer serviceId;
        private Integer servicePackageId;
        private Integer schoolId;
        private Boolean isSettle;
        private Boolean bindingList;
        private Integer courseId;
        private String tradingName;
        private Integer schoolLocation;
        private String isAssess;
        private String applicantId;
        private String price;
        private Integer pageNum;
        private Integer pageSize;
        private String sorter;
    }

    @Getter
    @Setter
    @ToString
    public static class Update extends Parameters {
        private Integer id;
        private String type;
        private String state;
        private Integer peopleNumber;
        private String peopleType;
        private String peopleRemarks;
        private String serviceId;
        private String schoolId;
        private String urgentState;
        private String isSettle;
        private String isDepositUser;
        private String subagencyId;
        private String isPay;
        private String receiveTypeId;
        private String receiveDate;
        private String receivable;
        private String discount;
        private String received;
        private Integer installment;
        private String paymentVoucherImageUrl1;
        private String paymentVoucherImageUrl2;
        private String paymentVoucherImageUrl3;
        private String paymentVoucherImageUrl4;
        private String paymentVoucherImageUrl5;
        private String invoiceVoucherImageUrl1;
        private String invoiceVoucherImageUrl2;
        private String invoiceVoucherImageUrl3;
        private String invoiceVoucherImageUrl4;
        private String invoiceVoucherImageUrl5;
        private String kjPaymentImageUrl1;
        private String kjPaymentImageUrl2;
        private String lowPriceImageUrl;
        private String perAmount;
        private String amount;
        private String expectAmount;
        private String currency;
        private String exchangeRate;
        private String gst;
        private String deductGst;
        private String bonus;
        private String userId;
        private String applicantId;
        private String applicantBirthday;
        private String serviceOrderApplicantList;
        private String servicePackageIdsEOI;
        private String servicePackageIds;
        private String maraId;
        private String adviserId;
        private Integer recommendAdviserId;
        private String officialId;
        private String remarks;
        private String closedReason;
        private String information;
        private String isHistory;
        private String nutCloud;
        private String serviceAssessId;
        private String assessmentInstitution;
        private String verifyCode;
        private String refNo;
        private Integer courseId;
        private Integer schoolInstitutionLocationId;
        private String institutionTradingName;
        private Integer bindingOrderId;
        private String expectTimeEnrollment;
        private Boolean isApplyVisa;
        private String visaNumber;
        private String insuranceCompany;
        private String hasInsurance;
        private String isTransfer;
        private String transferRemarks;
        private String offerUrl;
        private String offerType;
        private String officialData;
        private String scoreOptions;
        private String zeroScoreOptions;
        private String scoreState;
        private String scoreMark;
        private String contractData;
        private String eoiType;
        private String isCOE;
        private String conCurrentCoe;
    }
}
