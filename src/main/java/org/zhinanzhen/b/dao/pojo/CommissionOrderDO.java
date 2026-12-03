package org.zhinanzhen.b.dao.pojo;

import java.io.Serializable;
import java.util.Date;

import lombok.Data;
import org.zhinanzhen.b.service.pojo.ReceiveTypeDTO;

@Data
public class CommissionOrderDO implements Serializable {

	private static final long serialVersionUID = 1L;

	private int id;

	private Date gmtCreate;

	private String code;

	private int serviceOrderId;

	private String state;

	private String commissionState;
	
	private Date kjApprovalDate;

	private boolean isSettle;

	private boolean isDepositUser;

	private int schoolId;

	private int courseId;

	private int schoolInstitutionLocationId;

	private String studentCode;

	private int userId;

	private int adviserId;

	private double performanceRatio = 1.00;

	private boolean referralShare;

	private int officialId;

	private boolean isStudying;

	private int installmentNum;

	private int installment;

	private Date installmentDueDate;

	private String paymentVoucherImageUrl1;

	private String paymentVoucherImageUrl2;

	private String paymentVoucherImageUrl3;

	private String paymentVoucherImageUrl4;

	private String paymentVoucherImageUrl5;

	private double schoolPaymentAmount;

	private Date schoolPaymentDate;

	private String invoiceNumber;

	private Date dob;

	private Date startDate;

	private Date endDate;

	private double commission;

	private double tuitionFee;

	private double perTermTuitionFee;

	private int receiveTypeId;

	private Date receiveDate;

	private double perAmount;

	private double amount;

	private double expectAmount;
	
	private double sureExpectAmount;
	
	private String currency = "AUD";
	
	private double exchangeRate = 4.80;

	private double discount;

	private double gst;

	private double deductGst;

	private double bonus;

	private Date bonusDate;

	private Date zyDate;

	private String bankCheck;

	private boolean isChecked;

	private String remarks;
	
	private String refuseReason;

	private boolean isClose;

	private String applyState;

	private String verifyCode;

	private Date bankDate;

	private Date invoiceCreate;

	private ReceiveTypeDTO receiveTypeDTO;

	private double rate; //文案等级

	private Date submitIbDate;//提交移民局时间

	private Double commissionAmount; //计入佣金提点金额(确认)

	private double refund;//退款

	private String visaCertificate; // 签证凭证路径

	private String visaStatus; // 签证状态

	private String visaStatusSub; // 签证类型
}
