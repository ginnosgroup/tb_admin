package org.zhinanzhen.b.service.pojo;

import java.util.Date;
import java.util.List;

import org.zhinanzhen.b.dao.pojo.ServiceOrderDO;
import org.zhinanzhen.tb.service.pojo.AdviserDTO;
import org.zhinanzhen.tb.service.pojo.UserDTO;

import lombok.Getter;
import lombok.Setter;

public class CommissionOrderListDTO extends CommissionOrderDTO {

    // 两条顾问业绩记录对应同一笔学校发票。
    @Getter @Setter private Integer invoiceOrderId;
    @Getter @Setter private Double invoiceReceiptAmount;
    @Getter @Setter private Double invoiceExpectAmount;

	@Getter
	@Setter
	private String newId;

	@Getter
	@Setter
	private Date signingDate;

	@Getter
	@Setter
	private int subagencyId;

	@Getter
	@Setter
	private SubagencyDTO subagency;

	@Getter
	@Setter
	private UserDTO user;

	@Getter
	@Setter
	private Date birthday;

	@Getter
	@Setter
	private SchoolDTO school;

	@Getter
	@Setter
	private AdviserDTO adviser;
	
	@Getter
	@Setter
	private OfficialDTO official;

	@Getter
	@Setter
	private ReceiveTypeDTO receiveType;

	@Getter
	@Setter
	private int serviceId;

	@Getter
	@Setter
	private ServiceDTO service;

	@Getter
	@Setter
	private double totalPerAmount; // 总计应收
	
	@Getter
	@Setter
	private double totalPerAmountAUD; // 总计应收(澳币)
	
	@Getter
	@Setter
	private double totalPerAmountCNY; // 总计应收(人民币)

	@Getter
	@Setter
	private double totalAmount; // 总计收款
	
	@Getter
	@Setter
	private double totalAmountAUD; // 总计收款(澳币)
	
	@Getter
	@Setter
	private double totalAmountCNY; // 总计收款(人民币)
	
	@Getter
	@Setter
	private String refuseReason;

	@Getter
	@Setter
	private List<MailRemindDTO> mailRemindDTOS;

	@Getter
	@Setter
	private SchoolInstitutionListDTO schoolInstitutionListDTO;

	/*
	 * 记录培训学校的名字
	 */
	@Getter
	@Setter
	private String institutionTradingName;

	@Getter
	@Setter
	private boolean isRefunded = false;

	@Getter
	@Setter
	private boolean isCurrentAdvisor = true;

	@Getter
	@Setter
	private ServiceOrderDO serviceOrder;

}
