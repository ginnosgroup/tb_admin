package org.zhinanzhen.b.controller.nodes;

import java.util.Date;
import java.util.Map;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

import com.ikasoa.core.utils.ObjectUtil;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.zhinanzhen.b.dao.InsuranceCompanyDAO;
import org.zhinanzhen.b.dao.pojo.ServiceOrderInsuranceDO;
import org.zhinanzhen.b.service.ServiceOrderManageService;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.ServiceService;
import org.zhinanzhen.b.service.pojo.ServiceDTO;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.service.ServiceException;

import com.ikasoa.core.utils.StringUtil;
import com.ikasoa.web.workflow.Context;
import com.ikasoa.web.workflow.nodes.AbstractDecisionNode;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
@NoArgsConstructor
public abstract class SODecisionNode extends AbstractDecisionNode {
	// next_flow操作页
	protected final static String SUSPEND_NODE = "SuspendNode";

	@Resource
	protected ServiceOrderService serviceOrderService;

	@Resource
	protected ServiceService serviceService;

	@Resource
	protected InsuranceCompanyDAO insuranceCompanyDAO;

	@Resource
	protected ServiceOrderManageService serviceOrderManageService;

	public static SODecisionNode soDecisionNode;

	@PostConstruct
	public void init() {
		soDecisionNode = this;
		soDecisionNode.serviceService = this.serviceService;
		soDecisionNode.insuranceCompanyDAO = this.insuranceCompanyDAO;
		soDecisionNode.serviceOrderManageService = this.serviceOrderManageService;
	}
	@Override
	protected boolean saveNode(Context context) {
		try {
			ServiceOrderDTO serviceOrderDtoT = new ServiceOrderDTO();
			ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(getServiceOrderId(context));
			ServiceOrderDTO serviceorderManageDto = soDecisionNode.serviceOrderManageService.getServiceOrderById(getServiceOrderId(context));
			if (serviceOrderDto == null && serviceorderManageDto == null) {
				log.error("未找到服务订单:serviceOrderId=" + getServiceOrderId(context));
				return false;
			}
			serviceOrderDtoT = serviceOrderDto != null ? serviceOrderDto : serviceorderManageDto;
			String type = serviceOrderDtoT.getType();
			if ("VISA".equals(type)) { // 签证
//				String officialData = serviceOrderDto.getOfficialData();
//				if ("APPLY".equalsIgnoreCase(context.getParameter("state").toString()) && StringUtil.isEmpty(officialData)) {
//					return false;
//				}
				ServiceDTO serviceById = soDecisionNode.serviceService.getServiceById(serviceOrderDtoT.getServiceId());
				if (serviceById != null && (serviceById.getCode().contains("485") || serviceById.getCode().contains("500"))) {
					Object insuranceCompanyTmp = context.getParameter("insuranceCompany");
					String insuranceCompany = "";
					if (ObjectUtil.isNotNull(insuranceCompanyTmp)) {
						insuranceCompany = context.getParameter("insuranceCompany").toString();
					}
					Object hasInsurance = context.getParameter("hasInsurance");
					if (StringUtil.isNotEmpty(insuranceCompany)) {
						ServiceOrderInsuranceDO serviceOrderInsuranceDO = soDecisionNode.insuranceCompanyDAO.listServiceOrderInsuranceDOByServiceOrderId(serviceOrderDto.getId());
						if (ObjectUtil.isNull(serviceOrderInsuranceDO)) {
							soDecisionNode.insuranceCompanyDAO.addSserviceOrderInsurance(serviceOrderDtoT.getId(), Integer.valueOf(insuranceCompany));
						}
					}
					if (ObjectUtil.isNotNull(hasInsurance)) {
						serviceOrderDtoT.setIsInsuranceCompany((String) hasInsurance);
					}
				}
				if ("PAID".equals(getName())) {
					log.error("签证服务订单没有COE支付流程!");
					return false;
				}
			} else if ("OVST".equals(type)) {// 留学
				Object offerType = context.getParameter("offerType");
				Object offerUrl = context.getParameter("offerUrl");
				if (ObjectUtil.isNotNull(offerType)) {
					serviceOrderDtoT.setOfferType(offerType.toString());
				}
				if (ObjectUtil.isNotNull(offerUrl)) {
					serviceOrderDtoT.setOfferUrl(offerUrl.toString());
				}
				if ("WAIT".equals(getName())) {
					log.error("留学服务订单没有MARA审核流程!");
					return false;
				}
			} else if ("SIV".equals(type)) { // 独立技术移民
			} else if ("NSV".equals(type)) {
			} else if ("ZX".equals(type)) { // 咨询服务
				if (!"REVIEW,COMPLETE".contains(getName())){
					log.error("咨询服务订单没有此文案审核流程!");
					return false;
				}
			} else {
				log.error("服务类型错误:serviceOrderId=" + serviceOrderDtoT.getId() + ",type=" + type);
				return false;
			}
			log.info("context:" + context);
            serviceOrderDtoT.setState(getName());
			if (context.getParameter("refuseReason") != null) {
				serviceOrderDtoT.setRefuseReason(context.getParameter("refuseReason").toString());
				log.info("写入refuseReason:" + serviceOrderDtoT.getRefuseReason());
			}
			if (context.getParameter("closedReason") != null) {
				serviceOrderDtoT.setClosedReason(context.getParameter("closedReason").toString());
				log.info("写入closedReason:" + serviceOrderDtoT.getClosedReason());
			}
			if (context.getParameter("remarks") != null) {
				serviceOrderDtoT.setRemarks(context.getParameter("remarks").toString());
				log.info("写入remarks:" + serviceOrderDtoT.getRemarks());
			}
			if (context.getParameter("stateMark") != null) {
				serviceOrderDtoT.setStateMark(context.getParameter("stateMark").toString());
				log.info("写入stateMark:" + serviceOrderDtoT.getStateMark());
			}
			if (context.getParameter("stateMark2") != null) {
				serviceOrderDtoT.setStateMark2(context.getParameter("stateMark2").toString());
				log.info("写入stateMark2:" + serviceOrderDtoT.getStateMark2());
			}
			if (StringUtil.equals(getName(), "APPLY") || StringUtil.equals(getName(), "COMPLETE")
					|| StringUtil.equals(getName(), "PAID") || StringUtil.equals(getName(), "APPLY_FAILED")) {
				if (serviceOrderDtoT.getReadcommittedDate() == null)
					serviceOrderDtoT.setReadcommittedDate(new Date());
			}
			int coun = 0;
			if (serviceOrderDto != null) {
				coun = serviceOrderService.updateServiceOrder(serviceOrderDtoT);
				if (coun <= 0)
					throw new ServiceException("服务订单状态保存失败，请刷新后重试。");
			}
			if (serviceorderManageDto != null) {
				coun = soDecisionNode.serviceOrderManageService.updateServiceOrderManage(serviceorderManageDto);
				if (coun <= 0)
					throw new ServiceException("管理订单保存失败，请刷新后重试。");
			}
			log.info("保存流程状态成功:serviceOrderId=" + serviceOrderDtoT.getId() + ",state=" + getName());
		} catch (ServiceException e) {
			log.error("流程节点更新失败:" + e.getMessage(), e);
			context.putParameter("response", new Response<ServiceOrderDTO>(1,
					"流程节点更新失败:" + e.getMessage(), null));
			return false;
		}
		return true;
	}
	
	@Override
	public String[] nextNodeNames() {
		return null;
	}

	protected String getAp(Context context) {
		Map<String, Object> parameters = context.getParameters();
		if (!parameters.containsKey("ap")) {
			log.error("ap不存在!");
			return null;
		}
		return (String) parameters.get("ap");
	}

	protected int getServiceOrderId(Context context) {
		Map<String, Object> parameters = context.getParameters();
		if (!parameters.containsKey("serviceOrderId")) {
			log.error("serviceOrderId不存在!");
			return 0;
		}
		return (Integer) parameters.get("serviceOrderId");
	}

	protected String getNextState(Context context) {
		String[] stateList = nextNodeNames();
		if(stateList == null)
			return null;
		Map<String, Object> parameters = context.getParameters();
		if (parameters.containsKey("state")) {
			String state = getState((String) parameters.get("state"), stateList);
			if (state != null)
				return state;
			else {
				String states = "";
				for (String s : stateList)
					states += StringUtil.merge(s, "/");
				context.putParameter("response", new Response<ServiceOrderDTO>(1,
						StringUtil.merge("无效的状态参数!(可选状态为:" + states + ",但状态参数为:" + parameters.get("state")), null));
				return null;
			}
		} else {
			context.putParameter("response", new Response<ServiceOrderDTO>(1, "状态参数不存在!", null));
			return null;
		}
	}

	protected String getType(Context context) {
		Map<String, Object> parameters = context.getParameters();
		if (parameters.containsKey("type"))
			return (String) parameters.get("type");
		else {
			context.putParameter("response", new Response<ServiceOrderDTO>(1, "类型参数不存在!", null));
			return null;
		}
	}

	private String getState(String state, String... stateList) {
		for (String s : stateList) {
			if (s.equals(state))
				return state;
		}
		log.warn("状态未注册:" + state);
		return null;
	}

}
