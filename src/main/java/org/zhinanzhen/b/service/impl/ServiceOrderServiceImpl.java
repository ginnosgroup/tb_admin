package org.zhinanzhen.b.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikasoa.core.ErrorCodeEnum;
import com.ikasoa.core.utils.ListUtil;
import com.ikasoa.core.utils.MapUtil;
import com.ikasoa.core.utils.ObjectUtil;
import com.ikasoa.core.utils.StringUtil;
import lombok.Data;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import org.zhinanzhen.b.config.GlobalThreadPool;
import org.zhinanzhen.b.config.ServiceOrderBatchContext;
import org.zhinanzhen.b.config.ServiceOrderBatchLoader;
import org.zhinanzhen.b.controller.nodes.SONodeFactory;
import org.zhinanzhen.b.dao.*;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.dao.pojo.customer.CustomerInformationDO;
import org.zhinanzhen.b.service.ServiceOrderManageService;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.VisaOfficialService;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.b.service.pojo.ant.Sorter;
import org.zhinanzhen.tb.dao.AdminUserDAO;
import org.zhinanzhen.tb.dao.AdviserDAO;
import org.zhinanzhen.tb.dao.RegionDAO;
import org.zhinanzhen.tb.dao.UserDAO;
import org.zhinanzhen.tb.dao.pojo.*;
import org.zhinanzhen.tb.service.ServiceException;
import org.zhinanzhen.tb.service.impl.BaseService;
import org.zhinanzhen.tb.service.pojo.AdviserDTO;
import org.zhinanzhen.tb.service.pojo.UserDTO;

import javax.annotation.Resource;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.stream.Collectors;

@Service("ServiceOrderService")
public class ServiceOrderServiceImpl extends BaseService implements ServiceOrderService {

    @Resource
    private ServiceOrderDAO serviceOrderDao;

    //	@Resource
//	private ServiceOrderReviewDAO serviceOrderReviewDao;
    @Resource
    private ServicePackagePriceDAO servicePackagePriceDAO;

    @Resource
    private ServiceOrderApplicantDAO serviceOrderApplicantDao;

    @Resource
    OfficialHandoverLogDao officialHandoverLogDao;

    @Resource
    private SchoolDAO schoolDao;

    @Resource
    private SubagencyDAO subagencyDao;

    @Resource
    private ServiceDAO serviceDao;

    @Resource
    private ReceiveTypeDAO receiveTypeDao;

    @Resource
    private UserDAO userDao;

    @Resource
    private ApplicantDAO applicantDao;

    @Resource
    private MaraDAO maraDao;

    @Resource
    private AdviserDAO adviserDao;

    @Resource
    private OfficialDAO officialDao;

    @Resource
    private KjDAO kjDao;

    @Resource
    private ServicePackageDAO servicePackageDao;

    @Resource
    private ServiceOrderCommentDAO serviceOrderCommentDao;

    @Resource
    private CommissionOrderDAO commissionOrderDao;

    @Resource
    private ServiceOrderOfficialRemarksDAO serviceOrderOfficialRemarksDao;

    @Resource
    private OfficialTagDAO officialTagDao;

    @Resource
    private VisaDAO visaDao;

    @Resource
    private AdminUserDAO adminUserDao;

    @Resource
    private ServiceAssessDao serviceAssessDao;

    @Resource
    private WXWorkDAO wxWorkDAO;

    @Resource
    private RegionDAO regionDAO;

    @Resource
    private MailRemindDAO mailRemindDAO;

    @Resource
    private CommissionOrderTempDAO commissionOrderTempDao;

    @Resource
    private SchoolCourseDAO schoolCourseDAO;

    @Resource
    private SchoolInstitutionDAO schoolInstitutionDAO;

    @Resource
    private SchoolInstitutionLocationDAO schoolInstitutionLocationDAO;

    @Resource
    private CustomerInformationDAO customerInformationDAO;

    @Resource
    private VisaOfficialDao visaOfficialDao;

    @Resource
    SONodeFactory soNodeFactory;

    @Resource
    private CommissionOrderDAO commissionOrderDAO;

    @Resource
    private CommissionOrderTempDAO commissionOrderTempDAO;

    @Resource
    private VisaOfficialService visaOfficialService;

    @Resource
    private InsuranceCompanyDAO insuranceCompanyDAO;

    @Resource
    private ServiceOrderOriginallyDAO serviceOrderOriginallyDAO;

    @Resource
    private VisaDAO visaDAO;

    @Resource
    private RefundDAO refundDAO;

    @Resource
    private CloudDiskFileDAO cloudDiskFileDAO;

    @Resource
    private ServiceOrderManageService serviceOrderManageService;

    @Resource
    private ServiceOrderManageDAO serviceOrderManageDAO;

    @Resource
    private ServiceDAO serviceDAO;

    @Resource
    private WebLogDAO webLogDAO;

    @Resource
    private ReviewAIDAO reviewAIDAO;

    private ServiceOrderBatchLoader batchLoader;

    private ServiceOrderBatchLoader getBatchLoader() {
        if (batchLoader == null) {
            batchLoader = new ServiceOrderBatchLoader(
                    serviceOrderDao, schoolDao, subagencyDao, serviceDao,
                    servicePackageDao, receiveTypeDao, userDao, applicantDao,
                    maraDao, adviserDao, officialDao, officialTagDao,
                    visaDao, serviceAssessDao, regionDAO, commissionOrderTempDao,
                    schoolCourseDAO, schoolInstitutionDAO, schoolInstitutionLocationDAO,
                    customerInformationDAO, serviceOrderApplicantDao, officialHandoverLogDao,
                    servicePackagePriceDAO, serviceOrderManageDAO, webLogDAO, reviewAIDAO,
                    mailRemindDAO
            );
        }
        return batchLoader;
    }

    private ServiceOrderBatchContext batchLoadRelatedData(List<ServiceOrderDO> orders) {
        return getBatchLoader().batchLoadRelatedData(orders);
    }

    @Override
    public int addServiceOrder(ServiceOrderDTO serviceOrderDto) throws ServiceException {
        if (serviceOrderDto == null) {
            ServiceException se = new ServiceException("serviceOrderDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (serviceOrderDto.getVerifyCode() != null) {
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao
                    .listCommissionOrderByVerifyCode(serviceOrderDto.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(serviceOrderDto.getVerifyCode());
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(serviceOrderDto.getVerifyCode());
            if ((commissionOrderDOS.size() > 0 || serviceOrderDao.listByVerifyCode(serviceOrderDto.getVerifyCode()).size() > 0
                    || visaDOS.size() > 0 || list.size() > 0) && !serviceOrderDto.getIsInsertEoi()) {
                ServiceException se = new ServiceException(
                        "对账code:" + serviceOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
        }
        // 判定留学订单是否为需要COE
        if ("OVST".equalsIgnoreCase(serviceOrderDto.getType())) {
            SchoolInstitutionDO schoolInstitutionDO = schoolCourseDAO.getSchoolInstitutionByCourseId(serviceOrderDto.getCourseId());
            if (schoolInstitutionDO != null) {
                if (!schoolInstitutionDO.isCOE()) {
                    serviceOrderDto.setIsCOE(null);
                }
            }
        }
        try {
            ServiceOrderDO serviceOrderByIdTmp = null;
            ServiceOrderDO serviceOrderDo = mapper.map(serviceOrderDto, ServiceOrderDO.class);
            ServiceDO serviceById = serviceDao.getServiceById(serviceOrderDo.getServiceId());
            // 免费订单与收费订单绑定
            if (serviceOrderDo.getBindingOrder() != null) {
                String code = serviceById.getCode().replaceAll("[^a-zA-Z0-9]", "");
                if (code.contains("485") || code.contains("500")) {
                    serviceOrderDo.setBindingOrder(0);
                }
                List<Integer> bybindingOrder = new ArrayList<>();
                double costPrince = 0.00;
                if (serviceOrderDo.getBindingOrder() > 0) {
                    checkBindingCommission(serviceOrderDo.getBindingOrder());
                    serviceOrderByIdTmp = serviceOrderDao.getServiceOrderById(serviceOrderDo.getBindingOrder());
                    if (code.equalsIgnoreCase("EOI") && !"SIV".equalsIgnoreCase(serviceOrderByIdTmp.getType())) {
                        return -2;
                    }
                    bybindingOrder = serviceOrderDao.listBybindingOrder(serviceOrderDo.getBindingOrder());
                    bybindingOrder.add(serviceOrderDo.getServiceId());
                    for (Integer a : bybindingOrder) {
                        ServicePackagePriceDO servicePackagePriceDOTmp = servicePackagePriceDAO.getByServiceId(a);
                        costPrince += servicePackagePriceDOTmp.getCostPrince();
                    }
                    int stateValue = stateDecision(serviceOrderDto.getState());
                    if (stateValue < 1) {
                        if (!code.contains("500")) {
                            if ((serviceOrderByIdTmp.getReceivable() * 0.6 - costPrince) < 0) {
                                return -1;
                            }
                        }
                    }
                    ServicePackagePriceDO servicePackagePriceDO = servicePackagePriceDAO.getByServiceId(serviceOrderDo.getServiceId());
                    serviceOrderDo.setCurrency(serviceOrderByIdTmp.getCurrency());
                    serviceOrderDo.setReceived(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setReceivable(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setAmount(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setGst(serviceOrderDo.getAmount() / 11);
                    serviceOrderDo.setDeductGst(serviceOrderDo.getAmount() - serviceOrderDo.getGst());
                    serviceOrderDo.setExpectAmount(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setPerAmount(servicePackagePriceDO.getCostPrince());
                }
//                // 更新被绑定订单下的佣金订单
//                VisaDO firstVisaByServiceOrderId = visaDao.getFirstVisaByServiceOrderId(serviceOrderByIdTmp.getId());
//                VisaDO secondVisaByServiceOrderId = visaDao.getSecondVisaByServiceOrderId(serviceOrderByIdTmp.getId());
//                double firstAmount = 0.00;
//                double secondAmount = 0.00;
//                if (firstVisaByServiceOrderId != null && secondVisaByServiceOrderId != null) {
//                    firstAmount = costPrince * firstVisaByServiceOrderId.getAmount() / (firstVisaByServiceOrderId.getAmount() + secondVisaByServiceOrderId.getAmount());
//                    secondAmount = costPrince * secondVisaByServiceOrderId.getAmount() / (firstVisaByServiceOrderId.getAmount() + secondVisaByServiceOrderId.getAmount());
//                    buildVisa(firstVisaByServiceOrderId, firstAmount);
//                    buildVisa(secondVisaByServiceOrderId, secondAmount);
//                    visaDao.updateVisa(firstVisaByServiceOrderId);
//                    visaDao.updateVisa(secondVisaByServiceOrderId);
//                }
//                if (firstVisaByServiceOrderId != null && secondVisaByServiceOrderId == null) {
//                    firstAmount = costPrince;
//                    buildVisa(firstVisaByServiceOrderId, firstAmount);
//                    visaDao.updateVisa(firstVisaByServiceOrderId);
//                }
            }
//            if (ObjectUtil.isNotNull(serviceById)) {
//                if ("EOI".equals(serviceById.getCode()) && serviceOrderDo.getServicePackageId() == 0) {
//                    serviceOrderDo.setApplicantId(0);
//                }
//            }
            // 留学订单同步申请人签证号
            if ("OVST".equals(serviceOrderDo.getType())) {
                ApplicantDO applicantDO = applicantDao.getById(serviceOrderDo.getApplicantId());
                if (StringUtil.isNotEmpty(serviceOrderDo.getVisaNumber())) {
                    applicantDO.setVisaCode(serviceOrderDo.getVisaNumber());
                    applicantDao.update(applicantDO);
                }
            }
            if (serviceOrderDao.addServiceOrder(serviceOrderDo) > 0) {
                // 添加职评中间表
                Integer serviceAssessCategoryId = serviceOrderDo.getServiceAssessCategoryId();
                if (!"OVST".equalsIgnoreCase(serviceOrderDo.getType())) {
                    if (serviceAssessCategoryId != null || ("EOI".equals(serviceById.getCode()) && serviceOrderDo.getServiceAssessId() != null)) {
                        serviceAssessDao.addServiceAssessCategory(serviceAssessCategoryId, serviceOrderDo.getServiceAssessId(), serviceOrderDo.getId());
                    }
                }
                if (ObjectUtil.isNotNull(serviceOrderByIdTmp)) {
                    AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderByIdTmp.getAdviserId());
                    ApplicantDTO applicantDto = null;
                    if (serviceOrderDo.getApplicantId() > 0)
                        applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
                    applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                            serviceOrderDo.getInformation());
                    OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
                    // 绑定成功发送邮件通知顾问
                    sendMail("jiaheng.xu@zhinanzhen.org", "免费订单绑定提醒:",
                            StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>", "您的订单已经绑定成功。", "<br>订单号:",
                                    serviceOrderDo.getId(), "<br/>申请人名称:", getApplicantName(applicantDto), "<br/>顾问:",
                                    adviserDo.getName(), "<br/>文案:", officialDo.getName(), "<br/>被绑定订单号:", serviceOrderByIdTmp.getId()));
                }
                serviceOrderDto.setId(serviceOrderDo.getId());
                return serviceOrderDto.getId();
            } else {
                return 0;
            }
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    private void checkBindingCommission(int bindingOrderId) throws ServiceException {
        VisaOfficialDO commission = visaOfficialDao.findCommissionForOrderOrChild(bindingOrderId);
        if (commission == null) {
            return;
        }
        String order = "服务订单 " + bindingOrderId;
        if (commission.getServiceOrderId() != bindingOrderId) {
            order += " 的子订单 " + commission.getServiceOrderId();
        }
        ServiceException exception = new ServiceException(order + " 已生成文案佣金单 " + commission.getId() + "，无法绑定");
        exception.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
        throw exception;
    }

    private void buildVisa(VisaDO firstVisaByServiceOrderId, double firstAmount) {
        double firstVisaByServiceOrderIdCommission  = firstVisaByServiceOrderId.getAmount() - firstAmount;
        if ("CNY".equals(firstVisaByServiceOrderId.getCurrency())) {
            BigDecimal bigDecimal = BigDecimal.valueOf(firstVisaByServiceOrderIdCommission);
            BigDecimal bigDecimalExc = new BigDecimal(firstVisaByServiceOrderId.getExchangeRate());
            BigDecimal divide = bigDecimal.divide(bigDecimalExc, 4, RoundingMode.HALF_UP);
            firstVisaByServiceOrderIdCommission = divide.doubleValue();
        }
        firstVisaByServiceOrderId.setGst(firstVisaByServiceOrderIdCommission / 11);
        firstVisaByServiceOrderId.setDeductGst(firstVisaByServiceOrderIdCommission - firstVisaByServiceOrderId.getGst());
        firstVisaByServiceOrderId.setBonus(firstVisaByServiceOrderId.getDeductGst() * 0.1);
        firstVisaByServiceOrderId.setExpectAmount(firstVisaByServiceOrderIdCommission);
    }

    @Override
    public int updateServiceOrder(ServiceOrderDTO serviceOrderDto) throws ServiceException {
        if (serviceOrderDto == null) {
            ServiceException se = new ServiceException("serviceOrderDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (serviceOrderDto.getId() <= 0) {
            ServiceException se = new ServiceException("id is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (serviceOrderDto.getVerifyCode() != null) {
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao
                    .listCommissionOrderByVerifyCode(serviceOrderDto.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(serviceOrderDto.getVerifyCode());
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(serviceOrderDto.getVerifyCode());
            if ((commissionOrderDOS.size() > 0 || list.size() > 0) && !serviceOrderDto.getIsInsertEoi()) {
                ServiceException se = new ServiceException(
                        "对账code:" + serviceOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            for (VisaDO visaDO : visaDOS) {
                if ((visaDO.getServiceOrderId() != serviceOrderDto.getId() && visaDO.getServiceOrderId() != serviceOrderDto.getApplicantParentId()) && !serviceOrderDto.getIsInsertEoi()) {
                    ServiceException se = new ServiceException(
                            "对账code:" + serviceOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                    se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                    throw se;
                }
            }
        }
        // 保存原顾问id或者文案id
        ServiceOrderDO serviceOrderById = null;
        serviceOrderById = serviceOrderDao.getServiceOrderById(serviceOrderDto.getId());
        if (serviceOrderById == null) {
            serviceOrderById = serviceOrderManageDAO.getServiceOrderById(serviceOrderDto.getId());
        }
        if (serviceOrderById == null) {
            return 0;
        }
        Integer bindingOrderId = serviceOrderDto.getBindingOrder();
        if (bindingOrderId != null && bindingOrderId > 0 && !bindingOrderId.equals(serviceOrderById.getBindingOrder())) {
            checkBindingCommission(bindingOrderId);
        }
        if (serviceOrderDto.getState() != null
                && !serviceOrderDto.getState().equalsIgnoreCase(serviceOrderById.getState()))
            ServiceOrderSettlementRules.validateStateChange(serviceOrderDto,
                    serviceOrderDto.getState(), serviceOrderDao);
        ServiceOrderOriginallyDO serviceOrderOriginallyDO = new ServiceOrderOriginallyDO();
        int adviserId = serviceOrderById.getAdviserId();
        int officialId = serviceOrderById.getOfficialId();
        int co = 0;
        if (adviserId != serviceOrderDto.getAdviserId()) {
            serviceOrderOriginallyDO.setServiceOrderId(serviceOrderById.getId());
            serviceOrderOriginallyDO.setAdviserId(adviserId);
            serviceOrderOriginallyDO.setNewAdviserId(adviserId);
            co++;
        }
        if (officialId != serviceOrderDto.getOfficialId()) {
            serviceOrderOriginallyDO.setServiceOrderId(serviceOrderById.getId());
            serviceOrderOriginallyDO.setOfficialId(officialId);
            serviceOrderOriginallyDO.setNewOfficialId(officialId);
            co++;
        }
        if (co > 0) {
            serviceOrderOriginallyDAO.addServiceOrderOriginallyDO(serviceOrderOriginallyDO);
        }
        String offerType1 = serviceOrderById.getOfferType();
        long time = serviceOrderDto.getGmtCreate().getTime();
        long timeTmp = 1721577600000L;
        if ("COMPLETE".equals(serviceOrderDto.getState()) && "OVST".equals(serviceOrderDto.getType()) && (timeTmp < time)) {
            String offerType = serviceOrderDto.getOfferType();
            if (StringUtil.isEmpty(offerType) && StringUtil.isEmpty(offerType1)) {
                ServiceException se = new ServiceException(
                        "当前留学订单" + serviceOrderDto.getId() + "没有设置offer类型，请核实");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
        }
        try {
            ServiceOrderDO _serviceOrderDo = null;
            _serviceOrderDo = serviceOrderDao.getServiceOrderById(serviceOrderDto.getId());
            if (_serviceOrderDo == null) {
                _serviceOrderDo = serviceOrderManageDAO.getServiceOrderById(serviceOrderDto.getId());
            }
            if (_serviceOrderDo == null) {
                return 0;
            }
            ServiceOrderDO serviceOrderDo = mapper.map(serviceOrderDto, ServiceOrderDO.class);
            ServiceDO serviceById = serviceDao.getServiceById(serviceOrderDo.getServiceId());
            List<ServiceOrderDTO> ziOrder = serviceOrderDao.getZiOrder(serviceOrderDo.getId());
            ServiceOrderDO serviceOrderByIdTmp = null;
            // 免费订单与收费订单绑定
            if (serviceOrderDo.getBindingOrder() != null) {
                if (serviceOrderDo.getBindingOrder() > 0) {
                    List<Integer> bybindingOrder = new ArrayList<>();
                    String code = serviceById.getCode().replaceAll("\\D", "");
                    serviceOrderByIdTmp = serviceOrderDao.getServiceOrderById(serviceOrderDo.getBindingOrder());
                    bybindingOrder = serviceOrderDao.listBybindingOrder(serviceOrderDo.getBindingOrder());
                    ServicePackagePriceDO servicePackagePriceDO = new ServicePackagePriceDO();
                    double costPrince = 0.00;
                    for (Integer a : bybindingOrder) {
                        ServicePackagePriceDO servicePackagePriceDOTmp = servicePackagePriceDAO.getByServiceId(a);
                        costPrince += servicePackagePriceDOTmp.getCostPrince();
                        if (a == serviceOrderDo.getServiceId()) {
                            servicePackagePriceDO = servicePackagePriceDOTmp;
                        }
                    }
                    int stateValue = stateDecision(serviceOrderDto.getState());
                    if (stateValue < 1) {
                        if (!code.contains("500")) {
                            if ((serviceOrderByIdTmp.getReceivable() * 0.6 - costPrince) < 0) {
                                return -1;
                            }
                        }
                    }
//                    serviceOrderDo.setCurrency(serviceOrderByIdTmp.getCurrency());
                    serviceOrderDo.setReceived(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setReceivable(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setAmount(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setGst(serviceOrderDo.getAmount() / 11);
                    serviceOrderDo.setDeductGst(serviceOrderDo.getAmount() - serviceOrderDo.getGst());
                    serviceOrderDo.setExpectAmount(servicePackagePriceDO.getCostPrince());
                    serviceOrderDo.setPerAmount(servicePackagePriceDO.getCostPrince());

//                    // 更新被绑定订单下的佣金订单
//                    VisaDO firstVisaByServiceOrderId = visaDao.getFirstVisaByServiceOrderId(serviceOrderByIdTmp.getId());
//                    VisaDO secondVisaByServiceOrderId = visaDao.getSecondVisaByServiceOrderId(serviceOrderByIdTmp.getId());
//                    double firstAmount = 0.00;
//                    double secondAmount = 0.00;
//                    if (firstVisaByServiceOrderId != null && secondVisaByServiceOrderId != null) {
//                        firstAmount = costPrince * firstVisaByServiceOrderId.getAmount() / (firstVisaByServiceOrderId.getAmount() + secondVisaByServiceOrderId.getAmount());
//                        secondAmount = costPrince * secondVisaByServiceOrderId.getAmount() / (firstVisaByServiceOrderId.getAmount() + secondVisaByServiceOrderId.getAmount());
//                        buildVisa(firstVisaByServiceOrderId, firstAmount);
//                        buildVisa(secondVisaByServiceOrderId, secondAmount);
//                        visaDao.updateVisa(firstVisaByServiceOrderId);
//                        visaDao.updateVisa(secondVisaByServiceOrderId);
//                    }
//                    if (firstVisaByServiceOrderId != null && secondVisaByServiceOrderId == null) {
//                        firstAmount = costPrince;
//                        buildVisa(firstVisaByServiceOrderId, firstAmount);
//                        visaDao.updateVisa(firstVisaByServiceOrderId);
//                    }
                    // 绑定成功发送邮件通知顾问
                    AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderByIdTmp.getAdviserId());
                    ApplicantDTO applicantDto = null;
                    if (serviceOrderDo.getApplicantId() > 0)
                        applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
                    applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                            serviceOrderDo.getInformation());
                    OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
                    sendMail(adviserDo.getEmail(), "免费订单绑定提醒:",
                            StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>", "您的订单已经绑定成功。", "<br>订单号:",
                                    serviceOrderDo.getId(), "<br/>申请人名称:", getApplicantName(applicantDto), "<br/>顾问:",
                                    adviserDo.getName(), "<br/>文案:", officialDo.getName(), "<br/>被绑定订单号:", serviceOrderByIdTmp.getId()));
                    // 更新被绑定订单下的文案佣金订单
                    List<VisaOfficialDTO> allvisaOfficialByServiceOrderId = visaOfficialDao.getAllvisaOfficialByServiceOrderId(serviceOrderByIdTmp.getId());
                    for (VisaOfficialDTO byServiceOrderId : allvisaOfficialByServiceOrderId) {
                        if (byServiceOrderId != null) {
                            VisaOfficialDTO visaOfficialDTO = mapper.map(byServiceOrderId, VisaOfficialDTO.class);
                            visaOfficialDTO.setIsRefund(true);
                            visaOfficialService.addVisa(visaOfficialDTO);
                        }
                    }
                }
            }
            if (serviceOrderDto.isSettle() != _serviceOrderDo.isSettle() && serviceOrderDto.isSettle() && _serviceOrderDo.getState().equalsIgnoreCase("PAID")) {
                serviceOrderDo.setState("COMPLETE");
            }
            LOG.info("修改服务订单(serviceOrderDo=" + serviceOrderDo + ").");
            if (ziOrder != null && ziOrder.size() > 0 && !"OVST".equals(serviceOrderDo.getType())) {
//                if (serviceOrderDo.getApplicantParentId() == 0) {
//                    serviceOrderDo.setApplicantId(0);
//                }
                for (ServiceOrderDTO serviceOrderDTO : ziOrder) {
                    serviceOrderDTO.setBindingOrder(serviceOrderDo.getBindingOrder());
                    serviceOrderDao.updateServiceOrder(mapper.map(serviceOrderDTO, ServiceOrderDO.class));
                }
            }
            int i = serviceOrderDao.updateServiceOrder(serviceOrderDo);
            ServiceOrderDTO serviceOrderManageDto = serviceOrderManageService.getserviceOrderManageByServiceOrderId(serviceOrderDo.getId());
            if (serviceOrderManageDto != null) {
                List<ServiceOrderDTO> childrenServiceOrder = serviceOrderManageService.listChildrenServiceOrder(serviceOrderManageDto.getId());
                serviceOrderManageDto.setAmount(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getAmount).sum());
                serviceOrderManageDto.setExpectAmount(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getExpectAmount).sum());
                serviceOrderManageDto.setBonus(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getBonus).sum());
                serviceOrderManageDto.setReceived(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getReceived).sum());
                serviceOrderManageDto.setReceivable(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getReceivable).sum());
                serviceOrderManageDto.setPerAmount(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getPerAmount).sum());
                serviceOrderManageDto.setGst(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getGst).sum());
                serviceOrderManageDto.setDeductGst(childrenServiceOrder.stream().mapToDouble(ServiceOrderDTO::getDeductGst).sum());
                serviceOrderManageService.updateServiceOrderManage(serviceOrderManageDto);
            }
            if (i > 0
                    && ((_serviceOrderDo.getMaraId() > 0 && serviceOrderDo.getMaraId() > 0
                    && _serviceOrderDo.getMaraId() != serviceOrderDo.getMaraId())
                    || (_serviceOrderDo.getOfficialId() > 0 && serviceOrderDo.getOfficialId() > 0
                    && _serviceOrderDo.getOfficialId() != serviceOrderDo.getOfficialId()))
                    && (!"PENDING".equalsIgnoreCase(serviceOrderDo.getState())
                    || StringUtil.equals("Retracted", serviceOrderDo.getStateMark2())))
                sendEmailOfUpdateOfficial(serviceOrderDo, _serviceOrderDo);
            if (i > 0
                    && ((_serviceOrderDo.getServiceId() > 0 && serviceOrderDo.getServiceId() > 0
                    && _serviceOrderDo.getServiceId() != serviceOrderDo.getServiceId()))
                    && (!"PENDING".equalsIgnoreCase(serviceOrderDo.getState())
                    || StringUtil.equals("Retracted", serviceOrderDo.getStateMark2())))
                sendEmailOfUpdateServiceId(serviceOrderDo, _serviceOrderDo);
            if (i > 0 && "WAIT".equalsIgnoreCase(serviceOrderDo.getState())) {
                ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDo, "任务提醒:");
                AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
                OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
                MaraDO maraDo = maraDao.getMaraById(serviceOrderDo.getMaraId());
                ApplicantDTO applicantDto = new ApplicantDTO();
                if (serviceOrderDo.getApplicantId() > 0)
                    applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
                applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                        serviceOrderDo.getInformation());
                Date date = serviceOrderDo.getGmtCreate();
                String email = maraDo.getEmail();
                if (maraDo.getId() == 1000017) {
                    email = "maggie@zhinanzhen.org";
                }
                sendMail(email, "新任务提醒:",
                        StringUtil.merge("亲爱的mara:", maraDo.getName(), "<br/>", "您有一条新的服务订单任务请及时处理。", "<br>订单号:",
                                serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                adviserDo.getName(), "/文案:", officialDo.getName(), "/MARA:", maraDo.getName(),
                                "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()),  "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",
                                serviceOrderDo.getRemarks(),"<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
            }
            return i;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    private int stateDecision(String state) {
        int stateValue = 0;
        switch (state) {
                case "OREVIEW":
                    stateValue = 1;
                    break;
                case "APPLY":
                    stateValue = 1;
                    break;
                case "COMPLETE":
                    stateValue = 1;
                    break;
                case "FINISH":
                    stateValue = 1;
                    break;
                case "CLOSE":
                    stateValue = 1;
                    break;
                case "RECEIVED":
                    stateValue = 1;
                    break;
                case "PAID":
                    stateValue = 1;
                    break;
                case "WAIT":
                    stateValue = 1;
                    break;
                case "APPLY_FAILED":
                    stateValue = 1;
                    break;
                case "COMPLETE_FD":
                    stateValue = 1;
                    break;
                default:
                    stateValue = 0;
        }
        return stateValue;
    }

    private void sendEmailOfUpdateOfficial(ServiceOrderDO serviceOrderDo, ServiceOrderDO _serviceOrderDo) {
        ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDo, "任务提醒:");
        AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
        OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
        OfficialDO _officialDo = officialDao.getOfficialById(_serviceOrderDo.getOfficialId());
        if (ObjectUtil.orIsNull(adviserDo, officialDo, _officialDo))
            return;
        ApplicantDTO applicantDto = null;
        if (serviceOrderDo.getApplicantId() > 0)
            applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
        applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                serviceOrderDo.getInformation());
        Date date = serviceOrderDo.getGmtCreate();
        if (!"PENDING".equalsIgnoreCase(serviceOrderDo.getState()))
            sendMail(adviserDo.getEmail(), "变更任务提醒:",
                    StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>", "您的订单已经变更。", "<br>订单号:",
                            serviceOrderDo.getId(), "<br/>申请人名称:", getApplicantName(applicantDto), "<br/>顾问:",
                            adviserDo.getName(), "<br/>文案:", officialDo.getName(), "<br/>属性:",
                            getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(),
                            "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:", serviceOrderDo.getRemarks(),
                            "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                            serviceOrderMailDetail.getServiceOrderUrl()));
        if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())
                && !"PENDING".equalsIgnoreCase(serviceOrderDo.getState())) {
            if (_serviceOrderDo.getMaraId() > 0 && serviceOrderDo.getMaraId() > 0
                    && _serviceOrderDo.getMaraId() != serviceOrderDo.getMaraId()) {
                MaraDO maraDo = maraDao.getMaraById(serviceOrderDo.getMaraId());
                MaraDO _maraDo = maraDao.getMaraById(_serviceOrderDo.getMaraId());
                sendMail(maraDo.getEmail(), "新任务提醒:",
                        StringUtil.merge("亲爱的:", maraDo.getName(), "<br/>", "您有一条新的服务订单任务请及时处理。", "<br>订单号:",
                                serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                adviserDo.getName(), "/文案:", officialDo.getName(), "/MARA:", maraDo.getName(),
                                "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                                serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                sendMail(_maraDo.getEmail(), "变更任务提醒:", StringUtil.merge("亲爱的", _maraDo.getName(), ":<br/>", "您有的订单号:",
                        serviceOrderDo.getId(), "已从您这更改为Mara:", maraDo.getName()));
            }
        }
        if (_serviceOrderDo.getOfficialId() > 0 && serviceOrderDo.getOfficialId() > 0
                && _serviceOrderDo.getOfficialId() != serviceOrderDo.getOfficialId()) {
            if (!"PENDING".equalsIgnoreCase(serviceOrderDo.getState()))
                sendMail(officialDo.getEmail() + ",maggie@zhinanzhen.org", "新任务提醒:",
                        StringUtil.merge("亲爱的", officialDo.getName(), ":<br/>", "您有一条新的服务订单任务请及时处理。", "<br/>订单号:",
                                serviceOrderDo.getId(), "<br/>服务类型:", serviceOrderMailDetail.getType(),
                                serviceOrderMailDetail.getDetail(), "/顾问:", adviserDo.getName(), "/文案:",
                                officialDo.getName(), "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()),
                                "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>申请人基本信息:", applicantDto.getContent(),
                                "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
            if (StringUtil.equals("Retracted", serviceOrderDo.getStateMark2())) // 顾问提交审核后又撤回，提醒文案不同
                sendMail(_officialDo.getEmail() + ",maggie@zhinanzhen.org", "服务被撤回提醒:",
                        StringUtil.merge("亲爱的", _officialDo.getName(), ":<br/>您有一条服务订单已被撤回,如有服务相关问题请及时与顾问沟通<br/>订单号:",
                                serviceOrderDo.getId(), "<br/>服务类型:", serviceOrderMailDetail.getType(),
                                serviceOrderMailDetail.getDetail(), "<br/>顾问:", adviserDo.getName(), "<br/>申请人基本信息:",
                                applicantDto.getContent(), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>备注:",
                                serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
            else if (!"PENDING".equalsIgnoreCase(serviceOrderDo.getState()))
                sendMail(_officialDo.getEmail() + ",maggie@zhinanzhen.org", "变更任务提醒:",
                        StringUtil.merge("亲爱的", _officialDo.getName(), ":<br/>", "您有的订单号:", serviceOrderDo.getId(),
                                "已从您这更改为文案:", officialDo.getName()));
        }
    }

    private void sendEmailOfUpdateServiceId(ServiceOrderDO serviceOrderDo, ServiceOrderDO _serviceOrderDo) {
        ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDo, "任务提醒:");
        AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
        OfficialDO _officialDo = officialDao.getOfficialById(_serviceOrderDo.getOfficialId());
        ApplicantDTO applicantDto = null;
        if (serviceOrderDo.getApplicantId() > 0)
            applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
        applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                serviceOrderDo.getInformation());
        Date date = serviceOrderDo.getGmtCreate();
        if (_serviceOrderDo.getServiceId() > 0 && serviceOrderDo.getServiceId() > 0
                && _serviceOrderDo.getServiceId() != serviceOrderDo.getServiceId()) {
            if (StringUtil.equals("Retracted", serviceOrderDo.getStateMark2()) && serviceOrderDo.isSubmitted()) { // 给会计发邮件
                int regionId = adviserDo.getRegionId();
                if (regionId > 0) {
                    List<KjDO> kjList = kjDao.listKjByRegionId(regionId);
                    if (kjList != null && kjList.size() > 0) {
                        String kjEmails = "candice.huang@zhinanzhen.org,"; //　所有会计邮件都同时发给Candice
                        for (KjDO kjDo : kjList)
                            kjEmails += kjDo.getEmail() + ",";
                        if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())) {
                            List<VisaDO> visaList = visaDao.listVisaByServiceOrderId(serviceOrderDo.getId());
                            if (visaList != null && visaList.size() > 0) {
                                String visaIds = "";
                                for (VisaDO visaDo : visaList)
                                    visaIds += visaDo.getId() + ",";
                                sendMail(kjEmails, "服务项目变更提醒:签证",
                                        StringUtil.merge("亲爱的会计", ":<br/>", "佣金订单关联服务项目已发生变更，如有问题请与顾问联系．<br/>佣金订单编号:",
                                                visaIds, "<br/>申请人基本信息:", applicantDto.getContent(), "<br/>顾问:",
                                                adviserDo.getName(), "<br/>文案:", _officialDo.getName(), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>备注:", serviceOrderDo.getRemarks(),

                                                "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date,
                                                "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                            }
                        }
                        if ("OVST".equalsIgnoreCase(serviceOrderDo.getType())) {
                            List<CommissionOrderDO> commissionOrderlist = commissionOrderDao
                                    .listCommissionOrderByServiceOrderId(serviceOrderDo.getId());
                            if (commissionOrderlist != null && commissionOrderlist.size() > 0) {
                                String commissionOrderIds = "";
                                for (CommissionOrderDO commissionOrderDo : commissionOrderlist)
                                    commissionOrderIds += commissionOrderDo.getId() + ",";
                                sendMail(kjEmails, "服务项目变更提醒:留学", StringUtil.merge("亲爱的会计", ":<br/>",
                                        "佣金订单关联服务项目已发生变更，如有问题请与顾问联系．<br/>佣金订单编号:", commissionOrderIds, "<br/>申请人基本信息:",
                                        applicantDto.getContent(), "<br/>顾问:", adviserDo.getName(), "<br/>文案:",
                                        _officialDo.getName(), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>备注:",
                                        serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(),
                                        "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    public int updateServiceOrderRviewState(int id, String reviewState) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return serviceOrderDao.updateReviewState(id, reviewState);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
	public int updateServiceOrderService(int id, int serviceId, int serviceAssessId) throws ServiceException {
		if (id <= 0) {
			ServiceException se = new ServiceException("id is null !");
			se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
			throw se;
		}
		try {
			return serviceOrderDao.updateService(id, serviceId, serviceAssessId);
		} catch (Exception e) {
			ServiceException se = new ServiceException(e);
			se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }


    @Override
    public int countServiceOrder(String type, List<String> excludeTypeList, String excludeState, List<String> stateList,
                                 String auditingState, List<String> reviewStateList, String urgentState, String startMaraApprovalDate,
                                 String endMaraApprovalDate, String startOfficialApprovalDate, String endOfficialApprovalDate,
                                 String startReadcommittedDate, String endReadcommittedDate, String startFinishDate, String endFinishDate, List<Integer> adviserRegionIdList,List<Integer> officialRegionIdList, Integer userId,
                                 String userName, String applicantName, Integer maraId, Integer adviserId, Integer officialId,
                                 Integer officialTagId, int parentId, int applicantParentId, boolean isNotApproved, Integer serviceId, Integer servicePackageId,
                                 Integer schoolId, Boolean isPay, Boolean isSettle, Boolean bindingList, Integer courseId, String tradingName, Integer schoolLocation, String isAssess, String price) throws ServiceException {
        if (bindingList != null && bindingList) {
            if ("OVST".equals(type)) {
                type = "bindingList2";
            } else if ("SIV".equals(type)) {
                type = "bindingList3";
            } else {
                type = "bindingList";
            }
        }
        if (isAssess != null) {
            List<String> states = new ArrayList<>();
            states.add("APPLY_FAILED");
            states.add("CLOSE");
            states.add("COMPLETE");
            states.add("COMPLETE_FD");
            states.add("FINISH");
            states.add("OREVIEW");
            states.add("PAID");
            states.add("RECEIVED");
            states.add("WAIT");
            if ("1".equalsIgnoreCase(isAssess)) {
                if (price != null) {
                    double priceDouble = Double.parseDouble(price);
                    return serviceOrderDao.countServiceOrder(type, excludeTypeList, excludeState, states, auditingState,
                            reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate),
                            theDateTo23_59_59(endMaraApprovalDate), theDateTo00_00_00(startOfficialApprovalDate),
                            theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                            theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId,
                            officialTagId, parentId, applicantParentId, isNotApproved, 24, servicePackageId, schoolId, isPay, isSettle, courseId, tradingName, schoolLocation, priceDouble);
                } else {
                    return serviceOrderDao.countServiceOrder(type, excludeTypeList, excludeState, states, auditingState,
                            reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate),
                            theDateTo23_59_59(endMaraApprovalDate), theDateTo00_00_00(startOfficialApprovalDate),
                            theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                            theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId,
                            officialTagId, parentId, applicantParentId, isNotApproved, 24, servicePackageId, schoolId, isPay, isSettle, courseId, tradingName, schoolLocation, null);
                }
            }
        }
        return serviceOrderDao.countServiceOrder(type, excludeTypeList, excludeState, stateList, auditingState,
                reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate),
                theDateTo23_59_59(endMaraApprovalDate), theDateTo00_00_00(startOfficialApprovalDate),
                theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId,
                officialTagId, parentId, applicantParentId, isNotApproved, serviceId, servicePackageId, schoolId, isPay, isSettle, courseId, tradingName, schoolLocation, null);
    }

    @Override
    public List<ServiceOrderDTO> listServiceOrder(String type, List<String> excludeTypeList, String excludeState,
                                                  List<String> stateList, String auditingState, List<String> reviewStateList, String urgentState,
                                                  String startMaraApprovalDate, String endMaraApprovalDate, String startOfficialApprovalDate,
                                                  String endOfficialApprovalDate, String startReadcommittedDate, String endReadcommittedDate, String startFinishDate, String endFinishDate,
                                                  List<Integer> adviserRegionIdList, List<Integer> officialRegionIdList, Integer userId, String userName, String applicantName, Integer maraId,
                                                  Integer adviserId, Integer officialId, Integer officialTagId, int parentId, int applicantParentId,
                                                  boolean isNotApproved, int pageNum, int pageSize, Sorter sorter, Integer serviceId, Integer servicePackageId, Integer schoolId,
                                                  Boolean isPay, Boolean isSettle, Boolean bindingList, Integer courseId, String tradingName, Integer schoolLocation, String isAssess, String price, Boolean isManage) throws ServiceException {
        schoolId = null;
        List<ServiceOrderDTO> serviceOrderDtoList = Collections.synchronizedList(new ArrayList<ServiceOrderDTO>());
        List<ServiceOrderDO> serviceOrderDoList = new ArrayList<ServiceOrderDO>();
        if (pageNum < 0)
            pageNum = DEFAULT_PAGE_NUM;
        if (pageSize < 0)
            pageSize = DEFAULT_PAGE_SIZE;
        String orderBy = "ORDER BY so.id DESC";
        if (sorter != null) {
            if (sorter.getId() != null)
                orderBy = StringUtil.merge("ORDER BY ", sorter.getOrderBy("so.id", sorter.getId()));
            if (sorter.getAdviserName() != null)
                orderBy = StringUtil.merge("ORDER BY ", sorter.getOrderBy("a.name", sorter.getAdviserName()));
        }
        if ("OVST".equalsIgnoreCase(type)) {
            isManage = null;
        }
        try {
            long t0 = System.currentTimeMillis();
            if (bindingList != null && bindingList) {
                if ("OVST".equalsIgnoreCase(type)) {
                    type = "bindingList2";
                } else if ("SIV".equalsIgnoreCase(type)) {
                    type = "bindingList3";
                } else {
                    type = "bindingList";
                }
            }
            if (StringUtil.isNotEmpty(isAssess)) {
                List<String> states = new ArrayList<>();
                states.add("APPLY_FAILED");
                states.add("CLOSE");
                states.add("COMPLETE");
                states.add("COMPLETE_FD");
                states.add("FINISH");
                states.add("OREVIEW");
                states.add("PAID");
                states.add("RECEIVED");
                states.add("WAIT");
                if (price != null) {
                    Double priceAmount = Double.valueOf(price);
                    serviceOrderDoList = serviceOrderDao.listServiceOrder(null, null, type, excludeTypeList, excludeState, states,
                            auditingState, reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate), theDateTo23_59_59(endMaraApprovalDate),
                            theDateTo00_00_00(startOfficialApprovalDate), theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                            theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId, officialTagId,
                            parentId, applicantParentId, isNotApproved, 24, servicePackageId, schoolId, isPay, isSettle,null, pageNum * pageSize, pageSize, orderBy, courseId, tradingName, schoolLocation, isAssess, priceAmount, isManage);
                } else {
                    serviceOrderDoList = serviceOrderDao.listServiceOrder(null, null, type, excludeTypeList, excludeState, states,
                            auditingState, reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate), theDateTo23_59_59(endMaraApprovalDate),
                            theDateTo00_00_00(startOfficialApprovalDate), theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                            theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId, officialTagId,
                            parentId, applicantParentId, isNotApproved, 24, servicePackageId, schoolId, isPay, isSettle,null, pageNum * pageSize, pageSize, orderBy, courseId, tradingName, schoolLocation, isAssess, null, isManage);
                }
            } else {
                serviceOrderDoList = serviceOrderDao.listServiceOrder(null, null, type, excludeTypeList, excludeState, stateList,
                        auditingState, reviewStateList, urgentState, theDateTo00_00_00(startMaraApprovalDate), theDateTo23_59_59(endMaraApprovalDate),
                        theDateTo00_00_00(startOfficialApprovalDate), theDateTo23_59_59(endOfficialApprovalDate), theDateTo00_00_00(startReadcommittedDate),
                        theDateTo23_59_59(endReadcommittedDate), theDateTo00_00_00(startFinishDate), theDateTo23_59_59(endFinishDate), adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId, officialTagId,
                        parentId, applicantParentId, isNotApproved, serviceId, servicePackageId, schoolId, isPay, isSettle,null, pageNum * pageSize, pageSize, orderBy, courseId, tradingName, schoolLocation, null, null, isManage);
            }
            long t1 = System.currentTimeMillis();
            LOG.info("[listServiceOrder] SQL查询完成, 耗时: {}ms, 结果数: {}", t1 - t0, serviceOrderDoList == null ? 0 : serviceOrderDoList.size());
            if (serviceOrderDoList == null)
                return null;

            List<ServiceOrderDO> collect = new ArrayList<>();
            long count = 0L;
            if ("bindingList".equals(type)) {
                collect = serviceOrderDoList.stream().filter(ServiceOrderDO -> !"OVST".equals(ServiceOrderDO.getType())).collect(Collectors.toList());
            } else {
                collect = serviceOrderDoList;
            }
            // 批量预加载关联数据
            ServiceOrderBatchContext batchContext = batchLoadRelatedData(collect);
            long t2 = System.currentTimeMillis();
            LOG.info("[listServiceOrder] 批量预加载完成, 耗时: {}ms", t2 - t1);
            CountDownLatch latch = new CountDownLatch(collect.size());
            for (int i = 0; i < collect.size(); i++) {
                ServiceOrderDO serviceOrderDo = collect.get(i);
                if (bindingList != null) {
                    if (bindingList) {
                        if (collect.get(i).getBindingOrder() != null && collect.get(i).getBindingOrder() > 0) {
                            continue;
                        }
                        serviceOrderDo.setDistributableAmount(serviceOrderDo.getReceivable());
                        List<Integer> listbindingOrder = serviceOrderDao.listBybindingOrder(serviceOrderDo.getId());
                        if (!listbindingOrder.isEmpty()) {
                            double costPrince = 0.00;
                            for (Integer a : listbindingOrder) {
                                costPrince += servicePackagePriceDAO.getByServiceId(a).getCostPrince();
                            }
                            serviceOrderDo.setDistributableAmount((serviceOrderDo.getReceivable() * 0.6) - costPrince);
                        }
                    }
                }
                ThreadPoolExecutor executor = GlobalThreadPool.getInstance();
                executor.submit(() -> {
                    try {
                        serviceOrderDtoList.add(putServiceOrderDTO(serviceOrderDo, batchContext));
                        // 只有在成功执行了任务后才减少计数器
                        latch.countDown(); // 完成任务，计数器减一
                    } catch (Exception e) {
                        latch.countDown();
                        e.printStackTrace();
                    }
                });
            }
            latch.await();
            long t3 = System.currentTimeMillis();
            LOG.info("[listServiceOrder] 逐条组装完成, 耗时: {}ms", t3 - t2);
            if (!serviceOrderDtoList.isEmpty()) {
                serviceOrderDtoList.get(0).setBindingOrderCount(count);
            }
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }

        return serviceOrderDtoList.stream().sorted(Comparator.comparing(ServiceOrderDTO::getId).reversed()).collect(Collectors.toList());
    }

    @Override
    public ServiceOrderDTO getServiceOrderById(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("service order id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        ServiceOrderDTO serviceOrderDto = null;
        try {
            ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(id);
            if (serviceOrderDo == null)
                return null;
            serviceOrderDo.setDistributableAmount(serviceOrderDo.getReceivable());
            List<Integer> listbindingOrder = serviceOrderDao.listBybindingOrder(serviceOrderDo.getId());
            if (!listbindingOrder.isEmpty()) {
                double costPrince = 0.00;
                for (Integer a : listbindingOrder) {
                    costPrince += servicePackagePriceDAO.getByServiceId(a).getCostPrince();
                }
                serviceOrderDo.setDistributableAmount((serviceOrderDo.getReceivable() * 0.6) - costPrince);
            }
            List<ServiceOrderDO> serviceOrderDOS = new ArrayList<>();
            serviceOrderDOS.add(serviceOrderDo);
            // 批量预加载关联数据
//            ServiceOrderBatchContext batchContext = batchLoadRelatedData(serviceOrderDOS);
            serviceOrderDto = putServiceOrderDTOV2(serviceOrderDo);
			/*
			serviceOrderDto = mapper.map(serviceOrderDo, ServiceOrderDTO.class);
			// 查询学校课程
			if (serviceOrderDto.getSchoolId() > 0) {
				SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDto.getSchoolId());
				if (schoolDo != null)
					serviceOrderDto.setSchool(mapper.map(schoolDo, SchoolDTO.class));
			}
			// 查询Subagency
			if (serviceOrderDto.getSubagencyId() > 0) {
				SubagencyDO subagencyDo = subagencyDao.getSubagencyById(serviceOrderDto.getSubagencyId());
				if (subagencyDo != null)
					serviceOrderDto.setSubagency(mapper.map(subagencyDo, SubagencyDTO.class));
			}
			// 查询服务
			ServiceDO serviceDo = serviceDao.getServiceById(serviceOrderDto.getServiceId());
			if (serviceDo != null)
				serviceOrderDto.setService(mapper.map(serviceDo, ServiceDTO.class));
			// 查询服务包类型
			if (serviceOrderDto.getServicePackageId() > 0) {
				ServicePackageDO servicePackageDo = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
				if (servicePackageDo != null)
					serviceOrderDto.setServicePackage(mapper.map(servicePackageDo, ServicePackageDTO.class));
			}
			// 查询收款方式
			ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(serviceOrderDto.getReceiveTypeId());
			if (receiveTypeDo != null)
				serviceOrderDto.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
			// 查询用户
			UserDO userDo = userDao.getUserById(serviceOrderDto.getUserId());
			if (userDo != null)
				serviceOrderDto.setUser(mapper.map(userDo, UserDTO.class));
			// 查询Mara
			MaraDO maraDo = maraDao.getMaraById(serviceOrderDto.getMaraId());
			if (maraDo != null)
				serviceOrderDto.setMara(mapper.map(maraDo, MaraDTO.class));
			// 查询顾问
			AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDto.getAdviserId());
			if (adviserDo != null)
				serviceOrderDto.setAdviser(mapper.map(adviserDo, AdviserDTO.class));
			// 查询顾问2
			if (serviceOrderDto.getAdviserId2() > 0) {
				AdviserDO adviserDo2 = adviserDao.getAdviserById(serviceOrderDto.getAdviserId2());
				if (adviserDo2 != null)
					serviceOrderDto.setAdviser2(mapper.map(adviserDo2, AdviserDTO.class));
			}
			// 查询文案
			OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDto.getOfficialId());
			if (officialDo != null)
				serviceOrderDto.setOfficial(mapper.map(officialDo, OfficialDTO.class));
			// 查询文案Tag
			OfficialTagDO officialTagDo = officialTagDao.getOfficialTagByServiceOrderId(serviceOrderDto.getId());
			if (officialTagDo != null)
				serviceOrderDto.setOfficialTag(mapper.map(officialTagDo, OfficialTagDTO.class));
			*/
            // 是否有创建过佣金订单
            if ("OVST".equalsIgnoreCase(serviceOrderDto.getType()))
                serviceOrderDto.setHasCommissionOrder(commissionOrderDao
                        .countCommissionOrderByServiceOrderIdAndExcludeCode(serviceOrderDto.getId(), null) > 0);
            else if ("VISA".equalsIgnoreCase(serviceOrderDto.getType()))
                serviceOrderDto.setHasCommissionOrder(
                        visaDao.countVisaByServiceOrderIdAndExcludeCode(serviceOrderDto.getId(), null) > 0);
            else
                serviceOrderDto.setHasCommissionOrder(false);
			/*
			// 查询子服务
			if (serviceOrderDto.getParentId() <= 0) {
				List<ChildrenServiceOrderDTO> childrenServiceOrderList = new ArrayList<>();
				List<ServiceOrderDO> list = serviceOrderDao.listByParentId(serviceOrderDto.getId());
				list.forEach(serviceOrder -> {
					ChildrenServiceOrderDTO childrenServiceOrderDto = mapper.map(serviceOrder,
							ChildrenServiceOrderDTO.class);
					ServicePackageDO servicePackageDo = servicePackageDao
							.getById(childrenServiceOrderDto.getServicePackageId());
					if (servicePackageDo != null)
						childrenServiceOrderDto.setServicePackageType(servicePackageDo.getType());
					childrenServiceOrderList.add(childrenServiceOrderDto);
				});
				serviceOrderDto.setChildrenServiceOrders(childrenServiceOrderList);
			}
			// 查询审核记录
//			putReviews(serviceOrderDto);

			// 查询职业名称
			ServiceAssessDO serviceAssessDO = serviceAssessDao.seleteAssessById(serviceOrderDto.getServiceAssessId());
			if (serviceAssessDO != null)
				serviceOrderDto.setServiceAssessDO(serviceAssessDO);
			*/
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
        return serviceOrderDto;
    }

    public ServiceOrderDTO putServiceOrderDTOV2(ServiceOrderDO serviceOrderDO) {
        ServiceOrderDTO serviceOrderDto = mapper.map(serviceOrderDO, ServiceOrderDTO.class);
        serviceOrderDto.setRecommendAdviserId(serviceOrderDO.getRecommendAdviserId());
        //获取旧文案信息
        Integer oldOfficialId = officialHandoverLogDao.getOldOfficial(serviceOrderDto.getId());
        if (oldOfficialId != null) {
            serviceOrderDto.setOldOfficial(officialDao.getOfficialById(oldOfficialId));
        }
        // 查询学校课程
        if (serviceOrderDto.getSchoolId() > 0) {
            SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDto.getSchoolId());
            if (schoolDo != null)
                serviceOrderDto.setSchool(mapper.map(schoolDo, SchoolDTO.class));
        }
        // 查询Subagency
        if (serviceOrderDto.getSubagencyId() > 0) {
            SubagencyDO subagencyDo = subagencyDao.getSubagencyById(serviceOrderDto.getSubagencyId());
            if (subagencyDo != null)
                serviceOrderDto.setSubagency(mapper.map(subagencyDo, SubagencyDTO.class));
        }
        // 查询服务
        ServiceDO serviceDo = serviceDao.getServiceById(serviceOrderDto.getServiceId());
        if (serviceDo != null) {
            if (serviceDo.getCode().contains("EOI")) {
                if (serviceOrderDto.getServicePackageId() == 0) {
                    StringBuilder eoiList = new StringBuilder();
                    List<ServiceOrderDTO> deriveOrder = serviceOrderDao.getDeriveOrder(serviceOrderDto.getId());
                    if (deriveOrder != null && !deriveOrder.isEmpty()) {
                        for (ServiceOrderDTO e : deriveOrder) {
                            ServicePackageDTO eoiService = servicePackageDao.getEOIService(e.getServicePackageId());
                            eoiList.append(eoiService.getServiceCode()).append(",");
                        }
                    }
                    if (StringUtils.isNotBlank(String.valueOf(eoiList))) {
                        serviceOrderDto.setEoiList(eoiList.substring(0, eoiList.length() - 1));
                    }
                }
                if (serviceOrderDto.getApplicantId() == 0 && serviceOrderDto.getApplicantParentId() == 0) {
                    List<ServiceAssessAndEOI> serviceAssessAndEOIList = new ArrayList<>();
                    List<ServiceOrderDTO> deriveOrder = serviceOrderDao.getDeriveOrder(serviceOrderDto.getId());
                    if (deriveOrder != null && !deriveOrder.isEmpty() && deriveOrder.get(0).getServiceAssessId() != null) {
                        deriveOrder.stream().collect(Collectors.groupingBy(ServiceOrderDTO::getServiceAssessId)).forEach((k, v) -> {
                            ServiceAssessAndEOI serviceAssessAndEOI = new ServiceAssessAndEOI();
                            ServiceAssessDO serviceAssessDO = serviceAssessDao.seleteAssessById(k);
                            if (serviceAssessDO != null) {
                                StringBuilder eoiNum = new StringBuilder();
                                serviceAssessAndEOI.setLabel(serviceAssessDO.getName());
                                serviceAssessAndEOI.setValue(k);
                                serviceAssessAndEOI.setKey(k);
                                for (ServiceOrderDTO serviceOrderDTO : v) {
                                    eoiNum.append(",").append(serviceOrderDTO.getServicePackageId());
                                }
                                serviceAssessAndEOI.setEoiServicePackageId(eoiNum.substring(1, eoiNum.length()));
                                serviceAssessAndEOIList.add(serviceAssessAndEOI);
                            }
                        });
                        serviceOrderDto.setServiceAssessAndEOIList(serviceAssessAndEOIList);
                    }
                }
                ServicePackageDO servicePackageDo = servicePackageDao.getEOIServiceCode(serviceOrderDto.getServicePackageId());
                if (ObjectUtil.isNotNull(servicePackageDo)) {
                    serviceDo.setCode(servicePackageDo.getType());
                }
            }
            serviceOrderDto.setService(mapper.map(serviceDo, ServiceDTO.class));
        }
        // 查询服务包类型
        if (serviceOrderDto.getServicePackageId() > 0) {
            ServicePackageDO servicePackageDAOById = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
            if ("EOI".equals(servicePackageDAOById.getType())) {
                ServicePackageDTO servicePackageDTO = servicePackageDao.getEOIService(serviceOrderDto.getServicePackageId());
                if (ObjectUtil.isNotNull(servicePackageDTO)) {
                    serviceOrderDto.setServicePackage(servicePackageDTO);
                }
            } else {
                ServicePackageDO servicePackageDo = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
                if (servicePackageDo != null)
                    serviceOrderDto.setServicePackage(mapper.map(servicePackageDo, ServicePackageDTO.class));
            }
        }
        // 查询收款方式
        ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(serviceOrderDto.getReceiveTypeId());
        if (receiveTypeDo != null)
            serviceOrderDto.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
        // 查询用户
        UserDO userDo = userDao.getUserById(serviceOrderDto.getUserId());
        if (userDo != null) {
            UserDTO userDto = mapper.map(userDo, UserDTO.class);
            if (serviceOrderDto.getUserId() > 0 && serviceOrderDto.getApplicantId() >= 0) {
                List<ServiceOrderApplicantDO> serviceOrderApplicantList = serviceOrderApplicantDao.list(serviceOrderDto.getId(), null);
//				List<ApplicantDO> applicantDoList = applicantDao.list(0, null, serviceOrderDto.getUserId(),
//						serviceOrderDto.getAdviserId(), 0, 999);
                List<ApplicantDTO> applicantDtoList = new ArrayList<>();
                serviceOrderApplicantList.forEach(serviceOrderApplicant -> {
                    ApplicantDO applicantDo = applicantDao.getById(serviceOrderApplicant.getApplicantId());
                    if (applicantDo != null) {
                        if (applicantDo.getFileUrl() == null) {
                            List<ServiceOrderApplicantDO> list = serviceOrderApplicantDao.list(serviceOrderDO.getId(), applicantDo.getId());
                            if (list != null) {
                                applicantDo.setFileUrl(list.get(0).getUrl());
                                applicantDo.setFirstControllerContents(list.get(0).getContent());
                            }
                        }
                        applicantDtoList.add(mapper.map(applicantDo, ApplicantDTO.class));
                    }
                });
                // 前端用 user.applicantList[0] 取申请人，[] 是 truthy 会取到 undefined；没有申请关联记录时用主申请人兜底
                addPrimaryApplicantFallback(applicantDtoList, serviceOrderDto);
                userDto.setApplicantList(applicantDtoList.isEmpty() ? null : applicantDtoList);
            }
            List<CloudDiskFile> cloudDiskFileList = cloudDiskFileDAO.listByUserIds(Collections.singletonList(userDto.getId()));
            if (cloudDiskFileList != null && !cloudDiskFileList.isEmpty()) {
                userDto.setFirstFileId(cloudDiskFileList.get(0).getFileId());
            }
            serviceOrderDto.setUser(userDto);
        }
        if (serviceOrderDto.getApplicantId() > 0) {
            ApplicantDO applicantDo = applicantDao.getById(serviceOrderDto.getApplicantId());
            if (applicantDo != null) {
                ApplicantDTO applicantDto = mapper.map(applicantDo, ApplicantDTO.class);
                applicantDto = buildApplicant(applicantDto, serviceOrderDO.getId(), serviceOrderDto.getNutCloud(),
                        serviceOrderDto.getInformation());
                serviceOrderDto.setApplicantId(applicantDto.getId());
                serviceOrderDto.setApplicant(applicantDto);
            } else {
                // 申请人记录已不存在（脏数据/被删），兜底空对象，避免前端读取 applicant.id 报错；
                // 行上的 applicantId 仍保留原值，前端可直接使用。
                serviceOrderDto.setApplicant(new ApplicantDTO());
            }
        } else {
            // applicantId 为 0（父订单/管理订单）时同样返回空对象，避免前端空指针
            serviceOrderDto.setApplicant(new ApplicantDTO());
        }
        // 查询Mara
        MaraDO maraDo = maraDao.getMaraById(serviceOrderDto.getMaraId());
        if (maraDo != null)
            serviceOrderDto.setMara(mapper.map(maraDo, MaraDTO.class));
        // 查询顾问
        AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDto.getAdviserId());
        if (adviserDo != null) {
            RegionDO regionDO = regionDAO.getRegionById(adviserDo.getRegionId());
            serviceOrderDto.setAdviser(mapper.map(adviserDo, AdviserDTO.class));
            serviceOrderDto.setAdviserName(adviserDo.getName());
            if (regionDO != null)
                serviceOrderDto.getAdviser().setRegionName(regionDO.getName());
            serviceOrderDto.getAdviser().setRegionDo(regionDO);
        }
        // 按推荐顾问ID补充推荐顾问信息，供 /serviceOrder/list 的单条查询返回。
        Integer recommendAdviserId = serviceOrderDto.getRecommendAdviserId();
        if (recommendAdviserId != null && recommendAdviserId > 0) {
            AdviserDO recommendAdviserDo = adviserDao.getAdviserById(recommendAdviserId);
            if (recommendAdviserDo != null) {
                AdviserDTO recommendAdviserDto = mapper.map(recommendAdviserDo, AdviserDTO.class);
                RegionDO recommendAdviserRegion = regionDAO.getRegionById(recommendAdviserDo.getRegionId());
                if (recommendAdviserRegion != null) {
                    recommendAdviserDto.setRegionName(recommendAdviserRegion.getName());
                    recommendAdviserDto.setRegionDo(recommendAdviserRegion);
                }
                serviceOrderDto.setRecommendAdviser(recommendAdviserDto);
            }
        }
        // 查询顾问2
        if (serviceOrderDto.getAdviserId2() > 0) {
            AdviserDO adviserDo2 = adviserDao.getAdviserById(serviceOrderDto.getAdviserId2());
            if (adviserDo2 != null)
                serviceOrderDto.setAdviser2(mapper.map(adviserDo2, AdviserDTO.class));
        }
        // 查询文案
        OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDto.getOfficialId());
        if (officialDo != null)
            serviceOrderDto.setOfficial(mapper.map(officialDo, OfficialDTO.class));
        // 查询文案Tag
        OfficialTagDO officialTagDo = officialTagDao.getOfficialTagByServiceOrderId(serviceOrderDto.getId());
        if (officialTagDo != null)
            serviceOrderDto.setOfficialTag(mapper.map(officialTagDo, OfficialTagDTO.class));
        // 查询子服务
        if (serviceOrderDto.getParentId() <= 0) {
            List<ChildrenServiceOrderDTO> childrenServiceOrderList = new ArrayList<>();
            List<ServiceOrderDO> list = serviceOrderDao.listByParentId(serviceOrderDto.getId());
            list.forEach(serviceOrder -> {
                ChildrenServiceOrderDTO childrenServiceOrderDto = mapper.map(serviceOrder,
                        ChildrenServiceOrderDTO.class);
                ServicePackageDO servicePackageDo = servicePackageDao
                        .getById(childrenServiceOrderDto.getServicePackageId()); // TODO:
                if (servicePackageDo != null)
                    childrenServiceOrderDto.setServicePackageType(servicePackageDo.getType());
                childrenServiceOrderList.add(childrenServiceOrderDto);
            });
            serviceOrderDto.setChildrenServiceOrders(childrenServiceOrderList);
        }

        List<Integer> cIds = new ArrayList<>();
        List<VisaDO> visaList = new ArrayList<>();
        if (serviceOrderDO.getParentId() != 0 || serviceOrderDO.getApplicantParentId() != 0)
            visaList = visaDao.listVisaByServiceOrderId((serviceOrderDO.getParentId()==0?serviceOrderDO.getApplicantParentId():serviceOrderDO.getParentId()));
        else
            visaList = visaDao.listVisaByServiceOrderId(serviceOrderDO.getId());
        if (visaList != null && visaList.size() > 0) {
            // 前端按签证行读取申请人：applicantId 为权威字段（基本类型，JSON 里必定存在），
            // applicant 对象仅作旧前端展示兼容，缺失时兜底空对象，避免字段被 @JsonInclude(NON_NULL) 吞掉。
            ApplicantDTO visaApplicant = serviceOrderDto.getApplicant() == null
                    ? new ApplicantDTO() : serviceOrderDto.getApplicant();
            int visaApplicantId = visaApplicant.getId() > 0 ? visaApplicant.getId()
                    : serviceOrderDto.getApplicantId();
            for (VisaDO visaDo : visaList) {
                cIds.add(visaDo.getId());
                visaDo.setApplicantId(visaApplicantId);
                visaDo.setApplicant(visaApplicant);
            }
        }
//			List<CommissionOrderDO> commissionOrderList = commissionOrderDao
//					.listCommissionOrderByServiceOrderId(serviceOrderDto.getId());
//			if (commissionOrderList != null && commissionOrderList.size() > 0) {
//				for (CommissionOrderDO commissionOrderDo : commissionOrderList)
//					cIds.add(commissionOrderDo.getId());
//			}
        serviceOrderDto.setVisaDOList(visaList);
        serviceOrderDto.setCIds(cIds);

        // 查询审核记录
        //putReviews(serviceOrderDto);
        //serviceOrderDtoList.add(serviceOrderDto);

        // 查询职业名称
        ServiceAssessDO serviceAssessDO = serviceAssessDao.seleteAssessById(serviceOrderDto.getServiceAssessId());
        if (serviceAssessDO != null) {
            serviceOrderDto.setServiceAssessDO(serviceAssessDO);
            ServiceCategory categoryIdByServiceOrderId = serviceAssessDao.getCategoryIdByServiceOrderId(serviceOrderDto.getId());
            if (categoryIdByServiceOrderId != null) {
                serviceOrderDto.setServiceCategory(categoryIdByServiceOrderId);
            }
        }
        if (serviceOrderDto.getServiceAssessId() != null && "0".equalsIgnoreCase(serviceOrderDto.getServiceAssessId())) {
            serviceOrderDto.setServiceAssessDO(new ServiceAssessDO());
        }
        List<MailRemindDO> mailRemindDOS = mailRemindDAO.list(null, null, null, serviceOrderDO.getId(), null, null, null, false, true);
        if (mailRemindDOS.size() > 0) {
            List<MailRemindDTO> mailRemindDTOS = new ArrayList<>();
            mailRemindDOS.forEach(mailRemindDO -> {
                MailRemindDTO map = mapper.map(mailRemindDO, MailRemindDTO.class);
                Integer adviserId = map.getAdviserId();
                Integer offcialId = map.getOffcialId();
                Integer kjId = map.getKjId();
                if (adviserId != null) {
                    AdviserDO adviserById = adviserDao.getAdviserById(adviserId);
                    map.setUserName(adviserById.getName());
                }
                if (offcialId != null) {
                    OfficialDO officialById = officialDao.getOfficialById(offcialId);
                    map.setUserName(officialById.getName());
                }
                if (kjId != null) {
                    KjDO kjById = kjDao.getKjById(kjId);
                    map.setUserName(kjById.getName());
                }
                mailRemindDTOS.add(map);
            });
            serviceOrderDto.setMailRemindDTOS(mailRemindDTOS);
        }

        //添加新学校相关
        if (serviceOrderDto.getCourseId() > 0) {
            SchoolCourseDO schoolCourseDO = schoolCourseDAO.schoolCourseById(serviceOrderDto.getCourseId());
            if (schoolCourseDO != null) {
                SchoolInstitutionDO schoolInstitutionDO = schoolInstitutionDAO.getSchoolInstitutionById(schoolCourseDO.getProviderId());
                if (schoolInstitutionDO != null) {
                    String tradingName = schoolInstitutionDO.getInstitutionTradingName();
                    if (StringUtil.isNotEmpty(tradingName) && tradingName.contains(";")) {
                        List<String> tradingNames = ListUtil.buildArrayList(tradingName.split(";"));
                        if (tradingNames.stream().anyMatch(a -> a.equalsIgnoreCase(serviceOrderDto.getInstitutionTradingName()))) {
                            schoolInstitutionDO.setInstitutionTradingName(serviceOrderDto.getInstitutionTradingName());
                        }
                    }
                    serviceOrderDto.setSchoolInstitutionListDTO(mapper.map(schoolInstitutionDO, SchoolInstitutionListDTO.class));
                }
                serviceOrderDto.getSchoolInstitutionListDTO().setSchoolCourseDO(schoolCourseDO);
                if (serviceOrderDto.getSchoolInstitutionLocationId() > 0) {
                    SchoolInstitutionLocationDO schoolInstitutionLocationDO = schoolInstitutionLocationDAO.getById(serviceOrderDto.getSchoolInstitutionLocationId());
                    serviceOrderDto.getSchoolInstitutionListDTO().setSchoolInstitutionLocationDO(schoolInstitutionLocationDO);
                }
            }
        }

        // 汇率币种计算金额
        Double exchangeRate = serviceOrderDto.getExchangeRate();
        if ("AUD".equalsIgnoreCase(serviceOrderDto.getCurrency())) {
            serviceOrderDto.setAmountAUD(serviceOrderDto.getAmount());
            serviceOrderDto.setAmountCNY(roundHalfUp2(serviceOrderDto.getAmount() * exchangeRate));
            serviceOrderDto.setPerAmountAUD(serviceOrderDto.getPerAmount());
            serviceOrderDto.setPerAmountCNY(roundHalfUp2(serviceOrderDto.getPerAmount() * exchangeRate));
            serviceOrderDto.setExpectAmountAUD(serviceOrderDto.getExpectAmount());
            serviceOrderDto.setExpectAmountCNY(roundHalfUp2(serviceOrderDto.getExpectAmount() * exchangeRate));
            serviceOrderDto.setReceivableAUD(serviceOrderDto.getReceivable());
            serviceOrderDto.setReceivableCNY(roundHalfUp2(serviceOrderDto.getReceivable() * exchangeRate));
            serviceOrderDto.setDiscountAUD(serviceOrderDto.getDiscount());
            serviceOrderDto.setGstAUD(serviceOrderDto.getGst());
            serviceOrderDto.setDeductGstAUD(serviceOrderDto.getDeductGst());
            serviceOrderDto.setBonusAUD(serviceOrderDto.getBonus());
        }
        if ("CNY".equalsIgnoreCase(serviceOrderDto.getCurrency())) {
            serviceOrderDto.setAmountAUD(roundHalfUp2(serviceOrderDto.getAmount() / exchangeRate));
            serviceOrderDto.setAmountCNY(serviceOrderDto.getAmount());
            serviceOrderDto.setPerAmountAUD(roundHalfUp2(serviceOrderDto.getPerAmount() / exchangeRate));
            serviceOrderDto.setPerAmountCNY(serviceOrderDto.getPerAmount());
            serviceOrderDto.setExpectAmountAUD(roundHalfUp2(serviceOrderDto.getExpectAmount() / exchangeRate));
            serviceOrderDto.setExpectAmountCNY(serviceOrderDto.getExpectAmount());
            serviceOrderDto.setReceivableAUD(roundHalfUp2(serviceOrderDto.getReceivable() / exchangeRate));
            serviceOrderDto.setReceivableCNY(serviceOrderDto.getReceivable());
            serviceOrderDto.setDiscountAUD(roundHalfUp2(serviceOrderDto.getDiscount() / exchangeRate));
            serviceOrderDto.setGstAUD(roundHalfUp2(serviceOrderDto.getGst() / exchangeRate));
            serviceOrderDto.setDeductGstAUD(roundHalfUp2(serviceOrderDto.getDeductGst() / exchangeRate));
            serviceOrderDto.setBonusAUD(roundHalfUp2(serviceOrderDto.getBonus() / exchangeRate));
        }
        //判断是否生成文案佣金
        if (!serviceOrderDO.isPay() && (servicePackagePriceDAO.getByServiceId(serviceOrderDO.getServiceId()) != null && servicePackagePriceDAO.getByServiceId(serviceOrderDO.getServiceId()).getRuler() == 1) || serviceOrderDO.isPay()) {
            serviceOrderDto.setCreateVisaOffice(true);
        } else
            serviceOrderDto.setCreateVisaOffice(false);
        ServiceOrderDO parentServiceOrder = serviceOrderDao.getServiceOrderById(serviceOrderDO.getParentId());
        if (ObjectUtil.isNotNull(parentServiceOrder)) {
            if ("SIV".equals(parentServiceOrder.getType())) {
                String type = servicePackageDao.getById(serviceOrderDto.getServicePackageId()).getType();
                if ("ROI".equals(type) || "EOI".equals(type) || "VA".equals(type)) {
                    serviceOrderDto.setCreateVisaOffice(true);
                } else {
                    serviceOrderDto.setCreateVisaOffice(false);
                }
            }
        }
//        if (serviceOrderDO.getParentId() != 0) {
//            List<ServiceOrderDTO> deriveOrder = serviceOrderDao.getDeriveOrder(serviceOrderDO.getParentId());
//            if (deriveOrder != null && deriveOrder.size() == 2) {
//                AtomicInteger count = new AtomicInteger();
//                deriveOrder.forEach(e->{
//                    ServicePackageDO servicePackageDO = servicePackageDao.getById(e.getServicePackageId());
//                    if ("ROI".equals(servicePackageDO.getType())) {
//                        count.getAndIncrement();
//                    }
//                    if ("VISA".equals(serviceOrderDO.getType())) {
//                        count.getAndIncrement();
//                    }
//                    if (count.get() == 2) {
//                        serviceOrderDto.setCreateVisaOffice(true);
//                    }
//                });
//            }
//        }
        //判断是否提交mm资料
        if (customerInformationDAO.getByServiceOrderId(serviceOrderDO.getId()) != null) {
            serviceOrderDto.setSubmitMM(true);
        } else
            serviceOrderDto.setSubmitMM(false);
        // EOI数量排序
        if (serviceOrderDto.getEOINumber() != null && serviceOrderDto.getApplicantParentId() > 0) {
//            Integer eoiNumber = serviceOrderDao.getServiceOrderById(serviceOrderDto.getApplicantParentId()).getEOINumber();
            List<ServiceOrderDTO> ziOrder = serviceOrderDao.getZiOrder(serviceOrderDto.getApplicantParentId());
            List<ServiceOrderDTO> collect = ziOrder.stream().filter(ServiceOrderDTO -> ServiceOrderDTO.getEOINumber() != null).collect(Collectors.toList());
            serviceOrderDto.setSortEOI(serviceOrderDto.getEOINumber() + "/" + collect.size());
        }
        // 添加父订单EOI绑定标识
        if ("SIV".equals(serviceOrderDto.getType())) {
            List<ServicePackageListDO> list = servicePackageDao.list(serviceOrderDto.getServiceId(), 0, 200);
            list.forEach(e->{
                if ("EOI".equals(e.getType())) {
                    List<ChildrenServiceOrderDTO> childrenServiceOrders = serviceOrderDto.getChildrenServiceOrders();
                    ChildrenServiceOrderDTO childrenServiceOrderDTO = new ChildrenServiceOrderDTO();
                    childrenServiceOrderDTO.setServicePackageId(e.getId());
                    childrenServiceOrderDTO.setServicePackageType(e.getType());
                    if (childrenServiceOrderDTO.getId() != 0) {
                        childrenServiceOrders.add(childrenServiceOrderDTO);
                    }
                    serviceOrderDto.setChildrenServiceOrders(childrenServiceOrders);
                }
            });
            // 查询打包订单绑定的职评订单信息
            Integer bingDingAssOrderId = serviceOrderDao.getBingDingAssOrderId(serviceOrderDto.getId());
            if (bingDingAssOrderId != null) {
                serviceOrderDto.setBingdingAssessOrder(bingDingAssOrderId);
            }
        }
        // 判断offer文件路径是否为多个
        String offerUrl = serviceOrderDto.getOfferUrl();
        if (StringUtil.isNotEmpty(offerUrl)) {
            List<String> list = Arrays.asList(offerUrl.split(","));
            serviceOrderDto.setOfferUrls(list);
        }
        // 留学订单添加签证信息
        if ("OVST".equals(serviceOrderDto.getType())) {
            CommissionOrderTempDO commissionOrderTempByServiceOrderId = commissionOrderTempDAO.getCommissionOrderTempByServiceOrderId(serviceOrderDto.getId());
            if (ObjectUtil.isNotNull(commissionOrderTempByServiceOrderId)) {
                serviceOrderDto.setVisaStatus(commissionOrderTempByServiceOrderId.getVisaStatus());
                serviceOrderDto.setVisaCertificate(commissionOrderTempByServiceOrderId.getVisaCertificate());
                serviceOrderDto.setVisaStatusSub(commissionOrderTempByServiceOrderId.getVisaStatusSub());
            }
        }
        // 是否购买过保险
        if ("1".equals(serviceOrderDto.getIsInsuranceCompany())) {
            ServiceOrderInsuranceDO serviceOrderInsuranceDO = insuranceCompanyDAO.listServiceOrderInsuranceDOByServiceOrderId(serviceOrderDto.getId());
            if (ObjectUtil.isNotNull(serviceOrderInsuranceDO)) {
                List<InsuranceCompanyDO> list = insuranceCompanyDAO.list(serviceOrderInsuranceDO.getInsuranceCompanyId(), true, 0, 1);
                if (list != null && list.size() > 0) {
                    serviceOrderDto.setInsuranceCompanyDO(list.get(0));
                }
            }
        } else if ("0".equals(serviceOrderDto.getIsInsuranceCompany())) {
            serviceOrderDto.setIsInsuranceCompany("0");
        } else {
            serviceOrderDto.setIsInsuranceCompany("");
        }
        // 顾问以及文案资料大小合计
        Long officialDataSize =  cloudDiskFileDAO.listByOfficialId(null, serviceOrderDto.getUserId());
        Long adviserDataSize = cloudDiskFileDAO.listByAdviserId(serviceOrderDto.getAdviserId(), serviceOrderDto.getUserId());

        serviceOrderDto.setAdviserDataSize(adviserDataSize);
        serviceOrderDto.setOfficialDataSize(officialDataSize);

        ServiceOrderAndManage serviceOrderAndManage = serviceOrderManageDAO.getServiceOrderAndManageById(serviceOrderDto.getId());
        if (serviceOrderAndManage != null) {
            serviceOrderDto.setManageOrder(true);
            serviceOrderDto.setParentIdNew(serviceOrderAndManage.getServiceOrderManageId());
//            ServiceOrderDO serviceOrderById = serviceOrderManageDAO.getServiceOrderById(serviceOrderAndManage.getServiceOrderManageId());
//            if (ObjectUtil.isNotNull(serviceOrderById)) {
//                serviceOrderDto.setServiceOrderManage(serviceOrderById);
//            }
        }
        // 获取服务订单上传合同日志信息
        List<WebLogDTO> webLogDTOList = webLogDAO.listContractData(serviceOrderDto.getId());
        if (!webLogDTOList.isEmpty()) {
            serviceOrderDto.setContractDataList(webLogDTOList);
        }
        return serviceOrderDto;
    }

    public ServiceOrderDTO putServiceOrderDTO(ServiceOrderDO serviceOrderDO, ServiceOrderBatchContext ctx) {
        ServiceOrderDTO serviceOrderDto = mapper.map(serviceOrderDO, ServiceOrderDTO.class);
        serviceOrderDto.setRecommendAdviserId(serviceOrderDO.getRecommendAdviserId());
        //获取旧文案信息
        Integer oldOfficialId = ctx.oldOfficialMap.get(serviceOrderDto.getId());
        if (oldOfficialId != null) {
            serviceOrderDto.setOldOfficial(ctx.officialMap.get(oldOfficialId));
        }
        // 查询学校课程
        if (serviceOrderDto.getSchoolId() > 0) {
            SchoolDO schoolDo = ctx.schoolMap.get(serviceOrderDto.getSchoolId());
            if (schoolDo != null)
                serviceOrderDto.setSchool(mapper.map(schoolDo, SchoolDTO.class));
        }
        // 查询Subagency
        if (serviceOrderDto.getSubagencyId() > 0) {
            SubagencyDO subagencyDo = ctx.subagencyMap.get(serviceOrderDto.getSubagencyId());
            if (subagencyDo != null)
                serviceOrderDto.setSubagency(mapper.map(subagencyDo, SubagencyDTO.class));
        }
        // 查询服务
        ServiceDO serviceDo = ctx.serviceMap.get(serviceOrderDto.getServiceId());
        if (serviceDo != null) {
            if (serviceDo.getCode().contains("EOI")) {
                if (serviceOrderDto.getServicePackageId() == 0) {
                    StringBuilder eoiList = new StringBuilder();
                    List<ServiceOrderDTO> deriveOrder = serviceOrderDao.getDeriveOrder(serviceOrderDto.getId());
                    if (deriveOrder != null && !deriveOrder.isEmpty()) {
                        for (ServiceOrderDTO e : deriveOrder) {
                            ServicePackageDTO eoiService = servicePackageDao.getEOIService(e.getServicePackageId());
                            eoiList.append(eoiService.getServiceCode()).append(",");
                        }
                    }
                    if (StringUtils.isNotBlank(String.valueOf(eoiList))) {
                        serviceOrderDto.setEoiList(eoiList.substring(0, eoiList.length() - 1));
                    }
                }
                if (serviceOrderDto.getApplicantId() == 0 && serviceOrderDto.getApplicantParentId() == 0) {
                    List<ServiceAssessAndEOI> serviceAssessAndEOIList = new ArrayList<>();
                    List<ServiceOrderDTO> deriveOrder = serviceOrderDao.getDeriveOrder(serviceOrderDto.getId());
                    if (deriveOrder != null && !deriveOrder.isEmpty() && deriveOrder.get(0).getServiceAssessId() != null) {
                        deriveOrder.stream().collect(Collectors.groupingBy(ServiceOrderDTO::getServiceAssessId)).forEach((k, v) -> {
                            ServiceAssessAndEOI serviceAssessAndEOI = new ServiceAssessAndEOI();
                            ServiceAssessDO serviceAssessDO = ctx.serviceAssessMap.get(Integer.parseInt(k));
                            if (serviceAssessDO == null) {
                                serviceAssessDO = serviceAssessDao.seleteAssessById(k);
                            }
                            if (serviceAssessDO != null) {
                                StringBuilder eoiNum = new StringBuilder();
                                serviceAssessAndEOI.setLabel(serviceAssessDO.getName());
                                serviceAssessAndEOI.setValue(k);
                                serviceAssessAndEOI.setKey(k);
                                for (ServiceOrderDTO serviceOrderDTO : v) {
                                    eoiNum.append(",").append(serviceOrderDTO.getServicePackageId());
                                }
                                serviceAssessAndEOI.setEoiServicePackageId(eoiNum.substring(1, eoiNum.length()));
                                serviceAssessAndEOIList.add(serviceAssessAndEOI);
                            }
                        });
                        serviceOrderDto.setServiceAssessAndEOIList(serviceAssessAndEOIList);
                    }
                }
                ServicePackageDO servicePackageDo = servicePackageDao.getEOIServiceCode(serviceOrderDto.getServicePackageId());
                if (ObjectUtil.isNotNull(servicePackageDo)) {
                    serviceDo.setCode(servicePackageDo.getType());
                }
            }
            serviceOrderDto.setService(mapper.map(serviceDo, ServiceDTO.class));
        }
        // 查询服务包类型
        if (serviceOrderDto.getServicePackageId() > 0) {
            ServicePackageDO servicePackageDAOById = ctx.servicePackageMap.get(serviceOrderDto.getServicePackageId());
            if (servicePackageDAOById == null) {
                servicePackageDAOById = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
            }
            if (servicePackageDAOById != null && "EOI".equals(servicePackageDAOById.getType())) {
                ServicePackageDTO servicePackageDTO = servicePackageDao.getEOIService(serviceOrderDto.getServicePackageId());
                if (ObjectUtil.isNotNull(servicePackageDTO)) {
                    serviceOrderDto.setServicePackage(servicePackageDTO);
                }
            } else if (servicePackageDAOById != null) {
                serviceOrderDto.setServicePackage(mapper.map(servicePackageDAOById, ServicePackageDTO.class));
            }
        }
        // 查询收款方式
        ReceiveTypeDO receiveTypeDo = ctx.receiveTypeMap.get(serviceOrderDto.getReceiveTypeId());
        if (receiveTypeDo != null)
            serviceOrderDto.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
        // 查询用户
        UserDO userDo = ctx.userMap.get(serviceOrderDto.getUserId());
        if (userDo != null) {
            UserDTO userDto = mapper.map(userDo, UserDTO.class);
            if (serviceOrderDto.getUserId() > 0 && serviceOrderDto.getApplicantId() >= 0) {
                List<ServiceOrderApplicantDO> serviceOrderApplicantList = ctx.serviceOrderApplicantMap.getOrDefault(serviceOrderDto.getId(), new ArrayList<>());
                List<ApplicantDTO> applicantDtoList = new ArrayList<>();
                serviceOrderApplicantList.forEach(serviceOrderApplicant -> {
                    ApplicantDO applicantDo = ctx.applicantMap.get(serviceOrderApplicant.getApplicantId());
                    if (applicantDo != null) {
                        if (applicantDo.getFileUrl() == null) {
                            List<ServiceOrderApplicantDO> list = serviceOrderApplicantDao.list(serviceOrderDO.getId(), applicantDo.getId());
                            if (list != null) {
                                applicantDo.setFileUrl(list.get(0).getUrl());
                                applicantDo.setFirstControllerContents(list.get(0).getContent());
                            }
                        }
                        applicantDtoList.add(mapper.map(applicantDo, ApplicantDTO.class));
                    }
                });
                // 前端用 user.applicantList[0] 取申请人，[] 是 truthy 会取到 undefined；没有申请关联记录时用主申请人兜底
                addPrimaryApplicantFallback(applicantDtoList, serviceOrderDto);
                userDto.setApplicantList(applicantDtoList.isEmpty() ? null : applicantDtoList);
            }
            serviceOrderDto.setUser(userDto);
        }
        if (serviceOrderDto.getApplicantId() > 0) {
            ApplicantDO applicantDo = ctx.applicantMap.get(serviceOrderDto.getApplicantId());
            if (applicantDo != null) {
                ApplicantDTO applicantDto = mapper.map(applicantDo, ApplicantDTO.class);
                applicantDto = buildApplicant(applicantDto, serviceOrderDO.getId(), serviceOrderDto.getNutCloud(),
                        serviceOrderDto.getInformation());
                serviceOrderDto.setApplicantId(applicantDto.getId());
                serviceOrderDto.setApplicant(applicantDto);
            } else {
                // 申请人记录已不存在（脏数据/被删），兜底空对象，避免前端读取 applicant.id 报错；
                // 行上的 applicantId 仍保留原值，前端可直接使用。
                serviceOrderDto.setApplicant(new ApplicantDTO());
            }
        } else {
            // applicantId 为 0（父订单/管理订单）时同样返回空对象，避免前端空指针
            serviceOrderDto.setApplicant(new ApplicantDTO());
        }
        // 查询Mara
        MaraDO maraDo = ctx.maraMap.get(serviceOrderDto.getMaraId());
        if (maraDo != null)
            serviceOrderDto.setMara(mapper.map(maraDo, MaraDTO.class));
        // 查询顾问
        AdviserDO adviserDo = ctx.adviserMap.get(serviceOrderDto.getAdviserId());
        if (adviserDo != null) {
            RegionDO regionDO = ctx.regionMap.get(adviserDo.getRegionId());
            serviceOrderDto.setAdviser(mapper.map(adviserDo, AdviserDTO.class));
            serviceOrderDto.setAdviserName(adviserDo.getName());
            if (regionDO != null)
                serviceOrderDto.getAdviser().setRegionName(regionDO.getName());
            serviceOrderDto.getAdviser().setRegionDo(regionDO);
        }
        // 列表使用批量预加载的顾问数据，避免逐条查询推荐顾问。
        Integer recommendAdviserId = serviceOrderDto.getRecommendAdviserId();
        if (recommendAdviserId != null && recommendAdviserId > 0) {
            AdviserDO recommendAdviserDo = ctx.adviserMap.get(recommendAdviserId);
            if (recommendAdviserDo != null) {
                AdviserDTO recommendAdviserDto = mapper.map(recommendAdviserDo, AdviserDTO.class);
                RegionDO recommendAdviserRegion = ctx.regionMap.get(recommendAdviserDo.getRegionId());
                if (recommendAdviserRegion != null) {
                    recommendAdviserDto.setRegionName(recommendAdviserRegion.getName());
                    recommendAdviserDto.setRegionDo(recommendAdviserRegion);
                }
                serviceOrderDto.setRecommendAdviser(recommendAdviserDto);
            }
        }
        // 查询顾问2
        if (serviceOrderDto.getAdviserId2() > 0) {
            AdviserDO adviserDo2 = ctx.adviserMap.get(serviceOrderDto.getAdviserId2());
            if (adviserDo2 != null)
                serviceOrderDto.setAdviser2(mapper.map(adviserDo2, AdviserDTO.class));
        }
        // 查询文案
        OfficialDO officialDo = ctx.officialMap.get(serviceOrderDto.getOfficialId());
        if (officialDo != null)
            serviceOrderDto.setOfficial(mapper.map(officialDo, OfficialDTO.class));
        // 查询文案Tag
        OfficialTagDO officialTagDo = ctx.officialTagMap.get(serviceOrderDto.getId());
        if (officialTagDo != null)
            serviceOrderDto.setOfficialTag(mapper.map(officialTagDo, OfficialTagDTO.class));
        // 查询子服务
        if (serviceOrderDto.getParentId() <= 0) {
            List<ChildrenServiceOrderDTO> childrenServiceOrderList = new ArrayList<>();
            List<ServiceOrderDO> list = ctx.childrenOrderMap.getOrDefault(serviceOrderDto.getId(), new ArrayList<>());
            list.forEach(serviceOrder -> {
                ChildrenServiceOrderDTO childrenServiceOrderDto = mapper.map(serviceOrder,
                        ChildrenServiceOrderDTO.class);
                ServicePackageDO servicePackageDo = ctx.servicePackageMap.get(childrenServiceOrderDto.getServicePackageId());
                if (servicePackageDo != null)
                    childrenServiceOrderDto.setServicePackageType(servicePackageDo.getType());
                childrenServiceOrderList.add(childrenServiceOrderDto);
            });
            serviceOrderDto.setChildrenServiceOrders(childrenServiceOrderList);
        }

        List<Integer> cIds = new ArrayList<>();
        List<VisaDO> visaList = new ArrayList<>();
        int visaLookupId = serviceOrderDO.getParentId() == 0 ? serviceOrderDO.getApplicantParentId() : serviceOrderDO.getParentId();
        if (serviceOrderDO.getParentId() != 0 || serviceOrderDO.getApplicantParentId() != 0)
            visaList = ctx.visaMap.getOrDefault(visaLookupId, new ArrayList<>());
        else
            visaList = ctx.visaMap.getOrDefault(serviceOrderDO.getId(), new ArrayList<>());
        if (visaList != null && visaList.size() > 0) {
            // 前端按签证行读取申请人：applicantId 为权威字段（基本类型，JSON 里必定存在），
            // applicant 对象仅作旧前端展示兼容，缺失时兜底空对象，避免字段被 @JsonInclude(NON_NULL) 吞掉。
            ApplicantDTO visaApplicant = serviceOrderDto.getApplicant() == null
                    ? new ApplicantDTO() : serviceOrderDto.getApplicant();
            int visaApplicantId = visaApplicant.getId() > 0 ? visaApplicant.getId()
                    : serviceOrderDto.getApplicantId();
            for (VisaDO visaDo : visaList) {
                cIds.add(visaDo.getId());
                visaDo.setApplicantId(visaApplicantId);
                visaDo.setApplicant(visaApplicant);
            }
        }
        serviceOrderDto.setVisaDOList(visaList);
        serviceOrderDto.setCIds(cIds);

        // 查询职业名称
        ServiceAssessDO serviceAssessDO = null;
        if (serviceOrderDto.getServiceAssessId() != null) {
            try {
                serviceAssessDO = ctx.serviceAssessMap.get(Integer.parseInt(serviceOrderDto.getServiceAssessId()));
            } catch (NumberFormatException ignored) {}
        }
        if (serviceAssessDO == null && serviceOrderDto.getServiceAssessId() != null) {
            serviceAssessDO = serviceAssessDao.seleteAssessById(serviceOrderDto.getServiceAssessId());
        }
        if (serviceAssessDO != null) {
            serviceOrderDto.setServiceAssessDO(serviceAssessDO);
            ServiceCategory categoryIdByServiceOrderId = serviceAssessDao.getCategoryIdByServiceOrderId(serviceOrderDto.getId());
            if (categoryIdByServiceOrderId != null) {
                serviceOrderDto.setServiceCategory(categoryIdByServiceOrderId);
            }
        }
        if (serviceOrderDto.getServiceAssessId() != null && "0".equalsIgnoreCase(serviceOrderDto.getServiceAssessId())) {
            serviceOrderDto.setServiceAssessDO(new ServiceAssessDO());
        }
        List<MailRemindDO> mailRemindDOS = ctx.mailRemindMap.getOrDefault(serviceOrderDO.getId(), new ArrayList<>());
        if (mailRemindDOS.size() > 0) {
            List<MailRemindDTO> mailRemindDTOS = new ArrayList<>();
            mailRemindDOS.forEach(mailRemindDO -> {
                MailRemindDTO map = mapper.map(mailRemindDO, MailRemindDTO.class);
                Integer adviserId = map.getAdviserId();
                Integer offcialId = map.getOffcialId();
                Integer kjId = map.getKjId();
                if (adviserId != null) {
                    AdviserDO adviserById = ctx.adviserMap.get(adviserId);
                    if (adviserById != null) map.setUserName(adviserById.getName());
                }
                if (offcialId != null) {
                    OfficialDO officialById = ctx.officialMap.get(offcialId);
                    if (officialById != null) map.setUserName(officialById.getName());
                }
                if (kjId != null) {
                    KjDO kjById = kjDao.getKjById(kjId);
                    map.setUserName(kjById.getName());
                }
                mailRemindDTOS.add(map);
            });
            serviceOrderDto.setMailRemindDTOS(mailRemindDTOS);
        }

        //添加新学校相关
        if (serviceOrderDto.getCourseId() > 0) {
            SchoolCourseDO schoolCourseDO = ctx.schoolCourseMap.get(serviceOrderDto.getCourseId());
            if (schoolCourseDO != null) {
                SchoolInstitutionDO schoolInstitutionDO = ctx.schoolInstitutionMap.get(schoolCourseDO.getProviderId());
                if (schoolInstitutionDO != null) {
                    String tradingName = schoolInstitutionDO.getInstitutionTradingName();
                    if (StringUtil.isNotEmpty(tradingName) && tradingName.contains(";")) {
                        List<String> tradingNames = ListUtil.buildArrayList(tradingName.split(";"));
                        if (tradingNames.stream().anyMatch(a -> a.equalsIgnoreCase(serviceOrderDto.getInstitutionTradingName()))) {
                            schoolInstitutionDO.setInstitutionTradingName(serviceOrderDto.getInstitutionTradingName());
                        }
                    }
                    serviceOrderDto.setSchoolInstitutionListDTO(mapper.map(schoolInstitutionDO, SchoolInstitutionListDTO.class));
                }
                if (serviceOrderDto.getSchoolInstitutionListDTO() != null) {
                    serviceOrderDto.getSchoolInstitutionListDTO().setSchoolCourseDO(schoolCourseDO);
                }
                if (serviceOrderDto.getSchoolInstitutionLocationId() > 0) {
                    SchoolInstitutionLocationDO schoolInstitutionLocationDO = ctx.schoolInstitutionLocationMap.get(serviceOrderDto.getSchoolInstitutionLocationId());
                    if (serviceOrderDto.getSchoolInstitutionListDTO() != null && schoolInstitutionLocationDO != null) {
                        serviceOrderDto.getSchoolInstitutionListDTO().setSchoolInstitutionLocationDO(schoolInstitutionLocationDO);
                    }
                }
            }
        }

        // 汇率币种计算金额
        Double exchangeRate = serviceOrderDto.getExchangeRate();
        if ("AUD".equalsIgnoreCase(serviceOrderDto.getCurrency())) {
            serviceOrderDto.setAmountAUD(serviceOrderDto.getAmount());
            serviceOrderDto.setAmountCNY(roundHalfUp2(serviceOrderDto.getAmount() * exchangeRate));
            serviceOrderDto.setPerAmountAUD(serviceOrderDto.getPerAmount());
            serviceOrderDto.setPerAmountCNY(roundHalfUp2(serviceOrderDto.getPerAmount() * exchangeRate));
            serviceOrderDto.setExpectAmountAUD(serviceOrderDto.getExpectAmount());
            serviceOrderDto.setExpectAmountCNY(roundHalfUp2(serviceOrderDto.getExpectAmount() * exchangeRate));
            serviceOrderDto.setReceivableAUD(serviceOrderDto.getReceivable());
            serviceOrderDto.setReceivableCNY(roundHalfUp2(serviceOrderDto.getReceivable() * exchangeRate));
            serviceOrderDto.setDiscountAUD(serviceOrderDto.getDiscount());
            serviceOrderDto.setGstAUD(serviceOrderDto.getGst());
            serviceOrderDto.setDeductGstAUD(serviceOrderDto.getDeductGst());
            serviceOrderDto.setBonusAUD(serviceOrderDto.getBonus());
        }
        if ("CNY".equalsIgnoreCase(serviceOrderDto.getCurrency())) {
            serviceOrderDto.setAmountAUD(roundHalfUp2(serviceOrderDto.getAmount() / exchangeRate));
            serviceOrderDto.setAmountCNY(serviceOrderDto.getAmount());
            serviceOrderDto.setPerAmountAUD(roundHalfUp2(serviceOrderDto.getPerAmount() / exchangeRate));
            serviceOrderDto.setPerAmountCNY(serviceOrderDto.getPerAmount());
            serviceOrderDto.setExpectAmountAUD(roundHalfUp2(serviceOrderDto.getExpectAmount() / exchangeRate));
            serviceOrderDto.setExpectAmountCNY(serviceOrderDto.getExpectAmount());
            serviceOrderDto.setReceivableAUD(roundHalfUp2(serviceOrderDto.getReceivable() / exchangeRate));
            serviceOrderDto.setReceivableCNY(serviceOrderDto.getReceivable());
            serviceOrderDto.setDiscountAUD(roundHalfUp2(serviceOrderDto.getDiscount() / exchangeRate));
            serviceOrderDto.setGstAUD(roundHalfUp2(serviceOrderDto.getGst() / exchangeRate));
            serviceOrderDto.setDeductGstAUD(roundHalfUp2(serviceOrderDto.getDeductGst() / exchangeRate));
            serviceOrderDto.setBonusAUD(roundHalfUp2(serviceOrderDto.getBonus() / exchangeRate));
        }
        //判断是否生成文案佣金
        if (!serviceOrderDO.isPay() && (ctx.servicePackagePriceMap.get(serviceOrderDO.getServiceId()) != null && ctx.servicePackagePriceMap.get(serviceOrderDO.getServiceId()).getRuler() == 1) || serviceOrderDO.isPay()) {
            serviceOrderDto.setCreateVisaOffice(true);
        } else
            serviceOrderDto.setCreateVisaOffice(false);
        ServiceOrderDO parentServiceOrder = ctx.childrenOrderMap.containsKey(serviceOrderDO.getParentId()) ?
                null : serviceOrderDao.getServiceOrderById(serviceOrderDO.getParentId());
        if (parentServiceOrder == null && serviceOrderDO.getParentId() > 0) {
            parentServiceOrder = serviceOrderDao.getServiceOrderById(serviceOrderDO.getParentId());
        }
        if (ObjectUtil.isNotNull(parentServiceOrder)) {
            if ("SIV".equals(parentServiceOrder.getType())) {
                ServicePackageDO spDo = ctx.servicePackageMap.get(serviceOrderDto.getServicePackageId());
                if (spDo == null) spDo = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
                String type = spDo != null ? spDo.getType() : null;
                if ("ROI".equals(type) || "EOI".equals(type) || "VA".equals(type)) {
                    serviceOrderDto.setCreateVisaOffice(true);
                } else {
                    serviceOrderDto.setCreateVisaOffice(false);
                }
            }
        }
        //判断是否提交mm资料
        if (ctx.customerInformationMap.get(serviceOrderDO.getId()) != null) {
            serviceOrderDto.setSubmitMM(true);
        } else
            serviceOrderDto.setSubmitMM(false);
        // EOI数量排序
        if (serviceOrderDto.getEOINumber() != null && serviceOrderDto.getApplicantParentId() > 0) {
            List<ServiceOrderDTO> ziOrder = serviceOrderDao.getZiOrder(serviceOrderDto.getApplicantParentId());
            List<ServiceOrderDTO> collect = ziOrder.stream().filter(ServiceOrderDTO -> ServiceOrderDTO.getEOINumber() != null).collect(Collectors.toList());
            serviceOrderDto.setSortEOI(serviceOrderDto.getEOINumber() + "/" + collect.size());
        }
        // 添加父订单EOI绑定标识
        if ("SIV".equals(serviceOrderDto.getType())) {
            List<ServicePackageListDO> list = servicePackageDao.list(serviceOrderDto.getServiceId(), 0, 200);
            list.forEach(e->{
                if ("EOI".equals(e.getType())) {
                    List<ChildrenServiceOrderDTO> childrenServiceOrders = serviceOrderDto.getChildrenServiceOrders();
                    ChildrenServiceOrderDTO childrenServiceOrderDTO = new ChildrenServiceOrderDTO();
                    childrenServiceOrderDTO.setServicePackageId(e.getId());
                    childrenServiceOrderDTO.setServicePackageType(e.getType());
                    if (childrenServiceOrderDTO.getId() != 0) {
                        childrenServiceOrders.add(childrenServiceOrderDTO);
                    }
                    serviceOrderDto.setChildrenServiceOrders(childrenServiceOrders);
                }
            });
            // 查询打包订单绑定的职评订单信息
            Integer bingDingAssOrderId = serviceOrderDao.getBingDingAssOrderId(serviceOrderDto.getId());
            if (bingDingAssOrderId != null) {
                serviceOrderDto.setBingdingAssessOrder(bingDingAssOrderId);
            }
        }
        // 判断offer文件路径是否为多个
        String offerUrl = serviceOrderDto.getOfferUrl();
        if (StringUtil.isNotEmpty(offerUrl)) {
            List<String> list = Arrays.asList(offerUrl.split(","));
            serviceOrderDto.setOfferUrls(list);
        }
        // 留学订单添加签证信息
        if ("OVST".equals(serviceOrderDto.getType())) {
            CommissionOrderTempDO commissionOrderTempByServiceOrderId = ctx.commissionOrderTempMap.get(serviceOrderDto.getId());
            if (ObjectUtil.isNotNull(commissionOrderTempByServiceOrderId)) {
                serviceOrderDto.setVisaStatus(commissionOrderTempByServiceOrderId.getVisaStatus());
                serviceOrderDto.setVisaCertificate(commissionOrderTempByServiceOrderId.getVisaCertificate());
                serviceOrderDto.setVisaStatusSub(commissionOrderTempByServiceOrderId.getVisaStatusSub());
            }
        }
        // 是否购买过保险
        if ("1".equals(serviceOrderDto.getIsInsuranceCompany())) {
            ServiceOrderInsuranceDO serviceOrderInsuranceDO = insuranceCompanyDAO.listServiceOrderInsuranceDOByServiceOrderId(serviceOrderDto.getId());
            if (ObjectUtil.isNotNull(serviceOrderInsuranceDO)) {
                List<InsuranceCompanyDO> insList = insuranceCompanyDAO.list(serviceOrderInsuranceDO.getInsuranceCompanyId(), true, 0, 1);
                if (insList != null && insList.size() > 0) {
                    serviceOrderDto.setInsuranceCompanyDO(insList.get(0));
                }
            }
        } else if ("0".equals(serviceOrderDto.getIsInsuranceCompany())) {
            serviceOrderDto.setIsInsuranceCompany("0");
        } else {
            serviceOrderDto.setIsInsuranceCompany("");
        }
        // 顾问以及文案资料大小合计
        Long officialDataSize =  cloudDiskFileDAO.listByOfficialId(null, serviceOrderDto.getUserId());
        Long adviserDataSize = cloudDiskFileDAO.listByAdviserId(serviceOrderDto.getAdviserId(), serviceOrderDto.getUserId());

        serviceOrderDto.setAdviserDataSize(adviserDataSize);
        serviceOrderDto.setOfficialDataSize(officialDataSize);

        ServiceOrderAndManage serviceOrderAndManage = ctx.serviceOrderManageMap.get(serviceOrderDto.getId());
        if (serviceOrderAndManage != null) {
            serviceOrderDto.setManageOrder(true);
            serviceOrderDto.setParentIdNew(serviceOrderAndManage.getServiceOrderManageId());
        }
        // 获取服务订单上传合同日志信息
        List<WebLogDTO> webLogDTOList = ctx.webLogMap.getOrDefault(serviceOrderDto.getId(), new ArrayList<>());
        if (!webLogDTOList.isEmpty()) {
            serviceOrderDto.setContractDataList(webLogDTOList);
        }
        // 获取AI审核数据
        List<ReviewAIDO> reviewAIList = ctx.reviewAIMap.getOrDefault(serviceOrderDto.getId(), new ArrayList<>());
        if (!reviewAIList.isEmpty()) {
            serviceOrderDto.setReviewAIList(reviewAIList);
        }
        return serviceOrderDto;
    }

    @Override
    public int deleteServiceOrderById(List<Integer> ids) throws ServiceException {
        if (ids == null) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        int i1 = 0;
        try {
            for (Integer id : ids) {
                ServiceOrderDO serviceOrderDO = null;
                ServiceOrderDO serviceOrderById = serviceOrderDao.getServiceOrderById(id);
                serviceOrderDO = serviceOrderById;
                i1 = serviceOrderDao.deleteServiceOrderById(id);
                if (ObjectUtil.isNotNull(serviceOrderDO) && serviceOrderDO.getEOINumber() != null) {
                    List<ServiceOrderDTO> ziOrder = serviceOrderDao.getDeriveOrder(serviceOrderDO.getApplicantParentId());
                    List<ServiceOrderDTO> collect = ziOrder.stream()
                            .filter(order -> order.getEOINumber() != null) // 过滤掉EOINumber为null的对象
                            .sorted(Comparator.comparing(ServiceOrderDTO::getEOINumber)) // 对剩余对象进行排序
                            .collect(Collectors.toList()); // 收集结果
                    for (int i = 0; i < collect.size(); i++) {
                        collect.get(i).setEOINumber(i + 1);
                        ServiceOrderDO map = mapper.map(collect.get(i), ServiceOrderDO.class);
                        serviceOrderDao.updateServiceOrder(map);
                    }
                    // 删除订单如果是打包EOI最后一个订单
                    int EOICount = 0;
                    List<VisaOfficialDO> visaOfficialDOS = new ArrayList<>();
                    ServiceOrderDO serviceOrderParentById = serviceOrderDao.getServiceOrderById(serviceOrderById.getApplicantParentId());
                    for (ServiceOrderDTO e : collect) {
                        VisaOfficialDO byServiceOrderId = visaOfficialDao.getByServiceOrderId(e.getId());
                        visaOfficialDOS.add(byServiceOrderId);
                        if (ObjectUtil.isNotNull(byServiceOrderId)) {
                            EOICount++;
                        }
                    }
                    if (ObjectUtil.isNotNull(serviceOrderParentById) && EOICount == (serviceOrderParentById.getEOINumber() - 1)) {
                        ServicePackagePriceDO byServiceId = servicePackagePriceDAO.getByServiceId(25);
                        VisaOfficialDO visaOfficialDO = visaOfficialDOS.stream().max(Comparator.comparing(VisaOfficialDO::getPredictCommission)).get();
                        visaOfficialDOS.remove(visaOfficialDO);
                        double pre = 0.00;
                        for (VisaOfficialDO e : visaOfficialDOS) {
                            Double predictCommission = e.getPredictCommissionAmount();
                            pre += (byServiceId.getMaxPrice() / EOICount) - predictCommission;
                        }
                        double rate = visaOfficialDO.getPredictCommission() / visaOfficialDO.getPredictCommissionAmount();
//                    double sum = visaOfficialDOS.stream().mapToDouble(VisaOfficialDO::getPredictCommissionAmount).sum();
                        double sum = 0.00;
                        double predictCommissionAmount = visaOfficialDO.getPredictCommissionAmount();
                        sum = predictCommissionAmount - (byServiceId.getMaxPrice() / serviceOrderParentById.getEOINumber()) + (byServiceId.getMaxPrice() / collect.size()) + pre;
                        visaOfficialDO.setPredictCommissionAmount(sum);
                        visaOfficialDO.setCommissionAmount(sum);
                        visaOfficialDO.setPredictCommission(sum * rate);
                        visaOfficialDO.setPredictCommissionCNY(visaOfficialDO.getPredictCommission() * visaOfficialDO.getExchangeRate());
                        visaOfficialDao.updateVisaOfficial(visaOfficialDO);
                    }
                }
            }
            return i1;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
	public int finish(int id) throws ServiceException {
		return serviceOrderDao.finishServiceOrder(id);
	}

    @Override
    public int Readcommitted(int id) throws ServiceException {
        return serviceOrderDao.ReadcommittedServiceOrder(id);
    }

    @Override
    @Transactional(rollbackFor = ServiceException.class)
    public ServiceOrderDTO approval(int id, int adminUserId, String adviserState, String maraState,
                                    String officialState, String kjState) throws ServiceException {
        sendRemind(id, adviserState, maraState, officialState);
        //createChat(id);
        return review(id, adminUserId, adviserState, maraState, officialState, kjState, "APPROVAL");
    }

    @Override
    public ServiceOrderDTO refuse(int id, int adminUserId, String adviserState, String maraState, String officialState,
                                  String kjState) throws ServiceException {
        sendRemind2(id, adviserState, maraState, officialState);
        return review(id, adminUserId, adviserState, maraState, officialState, kjState, "REFUSE");
    }

    @Override
    public void sendRemind(int id, String state) throws ServiceException {
        ServiceOrderDO serviceOrderDoT = new ServiceOrderDO();
        ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(id);
//        ServiceOrderDTO serviceOrderById = serviceOrderManageService.getServiceOrderById(id);
        if (serviceOrderDo != null) {
            serviceOrderDoT = serviceOrderDo;
        }
//        if (serviceOrderById != null) {
//
//        }
        ServiceAssessDO assessDO = serviceAssessDao.seleteAssessById(serviceOrderDoT.getServiceAssessId());
        if (serviceOrderDoT != null) {
            ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDoT, "新任务提醒:");
            UserDO user = serviceOrderMailDetail.getUser();
            AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDoT.getAdviserId());
            OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDoT.getOfficialId());
            ApplicantDTO applicantDto = null;
            if (serviceOrderDoT.getApplicantId() > 0)
                applicantDto = mapper.map(applicantDao.getById(serviceOrderDoT.getApplicantId()), ApplicantDTO.class);
            applicantDto = buildApplicant(applicantDto, serviceOrderDoT.getId(), serviceOrderDoT.getNutCloud(),
                    serviceOrderDoT.getInformation());
            Date date = serviceOrderDoT.getGmtCreate();
            if (adviserDo != null && officialDo != null && applicantDto != null) {
//				if ("REJECT".equals(state) || "WAIT".equals(state)) {
                if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType()) && "FINISH".equals(state)) {
                    String _title = StringUtil.merge("MARA审核通过提醒:", getApplicantName(applicantDto), "/签证");
                    // 发送给顾问
                    sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                            "您的订单已经审核完成请查看并进行下一步操作。<br>订单号:", serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:",
                            getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                            getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                            serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>创建时间:",
                            date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    // 发送给文案
                    sendMail(officialDo.getEmail(), _title, StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
                            "您的订单已经审核完成请查看并进行下一步操作。<br>订单号:", serviceOrderDoT.getId(), "<br/>服务类型:签证/申请人名称:",
                            getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                            getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                            serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>创建时间:",
                            date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    // 写入审核时间
                    if (serviceOrderDoT.getMaraApprovalDate() == null)
                        serviceOrderDoT.setMaraApprovalDate(new Date());
                }
            }
            if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType()) && "WAIT".equals(state)) {
                String _title = StringUtil.merge("已提交MARA申请提醒:", getApplicantName(applicantDto), "/签证");
                sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                        "您的服务订单已经提交mara申请，如有分期支付请及时联系客户进行补齐尾款。<br/>如订单未完成支付，文案无法提交移民局申请．请及时处理，避免造成延误！<br/>订单号:",
                        serviceOrderDoT.getId(), "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                        adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                        getPeopleTypeStr(serviceOrderDoT.getPeopleType()),
                        "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                        serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>创建时间:", date,
                        "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
            }
            if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType()) && "APPLY".equals(state)) {
                String _title = StringUtil.merge("已提交移民局申请提醒:", getApplicantName(applicantDto), "/签证");
                sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                        "您的服务订单已经提交移民局申请。<br>订单号:", serviceOrderDoT.getId(), "<br/>服务类型:签证/申请人名称:",
                        getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(),
                        "<br/>属性:", getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                        serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>创建时间:", date,
                        "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
            }
            if ("REVIEW".equals(state)) { // 给文案发邮件提醒，这时adviserState为REVIEW,officialState为NULL
                String title = ("VISA".equalsIgnoreCase(serviceOrderDoT.getType()) && assessDO != null) ? StringUtil.merge
                        (serviceOrderMailDetail.getTitle(), " -", assessDO.getName()) : serviceOrderMailDetail.getTitle();
                String userInfo = formatReviewMailUserInfo(user);
                String content =
                        StringUtil.merge("亲爱的", officialDo.getName(), ":<br/>您有一条新的服务订单任务请及时处理。<br/>订单号:", id,
                                "<br/>服务类型:", serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(),
                                "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(),
                                "<br/>用户信息:", userInfo, "<br/>客户基本信息:", applicantDto.getContent(),

                                "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl());
                if (officialDo != null) {
                    if (serviceOrderDoT.getSchoolId() > 0) {
                        SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDoT.getSchoolId());
                        if (schoolDo != null)
                            content = StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
                                    "您有一条新的服务订单任务请及时处理。<br>订单号:", id, "<br/>服务类型:留学/申请人名称:",
                                    getApplicantName(applicantDto), "/学校:", schoolDo.getName(), "/专业:", schoolDo.getSubject(), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(),
                                    "<br/>用户信息:", userInfo, "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                    "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl());
                    } else if (serviceOrderDoT.getCourseId() > 0) {
                        SchoolInstitutionListDTO institution = schoolCourseDAO.getSchoolInstitutionInfoByCourseId(serviceOrderDoT.getCourseId());
                        if (institution != null)
                            content = StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
                                    "您有一条新的服务订单任务请及时处理。<br>订单号:", id, "<br/>服务类型:留学/申请人名称:",
                                    getApplicantName(applicantDto), "/学校:", institution.getName(), "/专业:", institution.getSchoolCourseDO().getCourseName(), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(),
                                    "<br/>用户信息:", userInfo, "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                    "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl());
                    }
                }
                // 撤回/被驳回后重新提交时，邮件正文与上次完全相同（订单号、申请人、备注、创建时间都没变），
                // 会被 BaseService.sendMail 的 MD5(收件人+标题+正文) 去重逻辑拦掉，导致"重新提交不发邮件"。
                // 这里对"重新提交"(stateMark2=Retracted) 强制发送，sendMailAlways 不走去重。
                String reviewMailTo = officialDo.getEmail() + ",maggie@zhinanzhen.org";
                if ("Retracted".equalsIgnoreCase(serviceOrderDoT.getStateMark2())) {
                    LOG.info("重新提交,强制发送文案提醒邮件:serviceOrderId=" + serviceOrderDoT.getId());
                    sendMailAlways(reviewMailTo, title, content);
                } else {
                    sendMail(reviewMailTo, title, content);
                }
                // 写入文案审核时间
                if (serviceOrderDoT.getOfficialApprovalDate() == null)
                    serviceOrderDoT.setOfficialApprovalDate(new Date());
            }
            if ("OREVIEW".equals(state)) { // 告诉顾问文案已经开始审核了
                sendMail(adviserDo.getEmail(), serviceOrderMailDetail.getTitle(),
                        StringUtil.merge("亲爱的", adviserDo.getName(), ":<br/>您有一条服务订单已正在处理中。<br/>订单号:", id, "/服务类型:",
                                serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(), "/顾问:",
                                adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>创建时间:", date, "<br/>属性:",
                                getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                "<br/>备注:",
                                serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>",
                                serviceOrderMailDetail.getServiceOrderUrl()));
            }
            if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType()) && "WAIT".equals(state)) {
                // 写入文案提交Mara审核时间
                if (serviceOrderDoT.getSubmitMaraApprovalDate() == null)
                    serviceOrderDoT.setSubmitMaraApprovalDate(new Date());
            }
            if ("COMPLETE".equals(state)) {
                if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType())) {
                    String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/签证");
                    // 发送给顾问
                    sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                            "您的订单已经申请成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDoT.getId(), "/服务类型:签证/申请人名称:", getApplicantName(applicantDto),
                            "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                            getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                            serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(), "<br/>创建时间:",
                            date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    MaraDO maraDo = maraDao.getMaraById(serviceOrderDoT.getMaraId());
                    if (maraDo != null) {
                        // 发送给MARA
                        sendMail(maraDo.getEmail(), _title, StringUtil.merge("亲爱的:", maraDo.getName(), "<br/>",
                                "您的订单已经申请成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDoT.getId(), "<br/>服务类型:签证/申请人名称:",
                                getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    }

                }

                if ("OVST".equalsIgnoreCase(serviceOrderDoT.getType())) {
                    String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/留学");
                    String stateTips = "您的订单已经申请成功等待coe支付，请检查并进行下一步操作。<br>订单号:";
                    if ("REFUSE".equalsIgnoreCase(serviceOrderDoT.getStateMark())) {
                        _title = StringUtil.merge("提前扣佣留学佣金订单驳回:", getApplicantName(applicantDto), "/留学");
                        stateTips = "您的订单已被驳回。<br>订单号:";
                    }
                    // 发送给顾问
                    SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDoT.getSchoolId());
                    if (schoolDo != null) {
                        sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                                stateTips, serviceOrderDoT.getId(), "<br/>服务类型:留学/申请人名称:",
                                getApplicantName(applicantDto), "/学校:", schoolDo.getName(), "/专业:", schoolDo.getSubject(), "/顾问:",
                                adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    } else if (serviceOrderDoT.getCourseId() > 0) {
                        SchoolInstitutionListDTO institution = schoolCourseDAO.getSchoolInstitutionInfoByCourseId(serviceOrderDoT.getCourseId());
                        if (institution != null)
                            sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                                    stateTips, serviceOrderDoT.getId(), "<br/>服务类型:留学/申请人名称:",
                                    getApplicantName(applicantDto), "/学校:", institution.getName(), "/专业:", institution.getSchoolCourseDO().getCourseName(), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                    "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    }
                }

            }
            if ("COMPLETE_FD".equals(state)) {
                //提前扣拥 财务转账完成 状态
                String _title = StringUtil.merge("财务审核通过提醒:", getApplicantName(applicantDto), "/留学[提前扣拥]");
                if ("OVST".equalsIgnoreCase(serviceOrderDoT.getType())) {
                    if (officialDo != null) {
                        if (serviceOrderDoT.getSchoolId() > 0) {
                            SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDoT.getSchoolId());
                            if (schoolDo != null)
                                sendMail(officialDo.getEmail(), _title, StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
                                        "您有一条服务订单任务财务审核通过请及时处理。<br>订单号:", serviceOrderDoT.getId(), "<br/>服务类型:留学/申请人名称:",
                                        getApplicantName(applicantDto), "/学校:", schoolDo.getName(), "/专业:", schoolDo.getSubject(), "/顾问:",
                                        adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                        getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                        "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                        "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                        } else if (serviceOrderDoT.getCourseId() > 0) {
                            SchoolInstitutionListDTO institution = schoolCourseDAO.getSchoolInstitutionInfoByCourseId(serviceOrderDoT.getCourseId());
                            if (institution != null)
                                sendMail(officialDo.getEmail(), _title, StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
                                        "您有一条服务订单任务财务审核通过请及时处理。<br>订单号:", serviceOrderDoT.getId(), "<br/>服务类型:留学/申请人名称:",
                                        getApplicantName(applicantDto), "/学校:", institution.getName(), "/专业:", institution.getSchoolCourseDO().getCourseName(), "/顾问:",
                                        adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                        getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                        "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                        "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                        }
                    }
                }
            }
            if ("PAID".equals(state)) {
                // 写入会计审核时间
                if ("VISA".equalsIgnoreCase(serviceOrderDoT.getType())
                        || "SIV".equalsIgnoreCase(serviceOrderDoT.getType())
                        || "NSV".equalsIgnoreCase(serviceOrderDoT.getType()))
                    visaDao.listVisaByServiceOrderId(serviceOrderDoT.getId()).forEach(visaDo -> {
                        if (visaDo.getKjApprovalDate() == null) {
                            visaDo.setKjApprovalDate(new Date());
                            visaDao.updateVisa(visaDo);
                        }
                    });
                if ("OVST".equalsIgnoreCase(serviceOrderDoT.getType())) {
                    commissionOrderDao.listCommissionOrderByServiceOrderId(serviceOrderDoT.getId())
                            .forEach(commissionOrderDo -> {
                                if (commissionOrderDo.getKjApprovalDate() == null) {
                                    commissionOrderDo.setKjApprovalDate(new Date());
                                    commissionOrderDao.updateCommissionOrder(commissionOrderDo);
                                }
                            });
                    if ("PAID".equals(state)) {
                        String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/留学");
                        // 发送给顾问
                        SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDoT.getSchoolId());
                        if (schoolDo != null) {
                            sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(),
                                    "<br/>", "您的订单已经申请成功coe支付成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDoT.getId(),
                                    "<br/>服务类型:留学/申请人名称:", getApplicantName(applicantDto), "/学校:", schoolDo.getName(),
                                    "/专业:", schoolDo.getSubject(), "/顾问:", adviserDo.getName(), "/文案:",
                                    officialDo.getName(), "<br/>属性:", getPeopleTypeStr(serviceOrderDoT.getPeopleType()),
                                    "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(),
                                    "<br/>备注:", serviceOrderDoT.getRemarks(), "<br/>驳回原因:",
                                    serviceOrderDoT.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                    serviceOrderMailDetail.getServiceOrderUrl()));
                        } else if (serviceOrderDoT.getCourseId() > 0) {
                            SchoolInstitutionListDTO institution = schoolCourseDAO
                                    .getSchoolInstitutionInfoByCourseId(serviceOrderDoT.getCourseId());
                            if (institution != null)
                                sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(),
                                        "<br/>", "您的订单已经申请成功coe支付成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDoT.getId(),
                                        "<br/>服务类型:留学/申请人名称:", getApplicantName(applicantDto), "/学校:",
                                        institution.getName(), "/专业:", institution.getSchoolCourseDO().getCourseName(),
                                        "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                        getPeopleTypeStr(serviceOrderDoT.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDoT.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                                        serviceOrderDoT.getRemarks(), "<br/>驳回原因:", serviceOrderDoT.getRefuseReason(),
                                        "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                        }
                    }
                }
            }
            LOG.info("修改服务订单(serviceOrderDo={})..", serviceOrderDoT);
            if (serviceOrderDo != null) {
                serviceOrderDao.updateServiceOrder(serviceOrderDo);
            }
//            if (serviceOrderById != null) {
//                serviceOrderManageService.updateServiceOrderManage(serviceOrderById);
//            }
        }
    }

    /**
     * 合并提醒文案审核多条子订单。此方法仅供签证佣金创建时的父子订单同步流程使用，
     * 通用的 sendRemind 和其他流程的邮件发送保持原样。
     */
    @Override
    public void sendReviewRemindForOrders(List<Integer> serviceOrderIds) throws ServiceException {
        if (serviceOrderIds == null || serviceOrderIds.isEmpty())
            return;

        Map<Integer, List<ServiceOrderDO>> ordersByOfficialId = new LinkedHashMap<>();
        for (Integer serviceOrderId : serviceOrderIds) {
            if (serviceOrderId == null || serviceOrderId <= 0)
                continue;
            ServiceOrderDO order = serviceOrderDao.getServiceOrderById(serviceOrderId);
            if (order == null || order.getOfficialId() <= 0)
                continue;
            ordersByOfficialId.computeIfAbsent(order.getOfficialId(), key -> new ArrayList<>()).add(order);
        }

        for (Map.Entry<Integer, List<ServiceOrderDO>> entry : ordersByOfficialId.entrySet()) {
            OfficialDO official = officialDao.getOfficialById(entry.getKey());
            if (official == null || StringUtils.isBlank(official.getEmail()))
                continue;

            String title = null;
            StringBuilder content = new StringBuilder(StringUtil.merge("亲爱的", official.getName(),
                    ":<br/>您有以下新的服务订单任务请及时处理。"));
            int includedOrderCount = 0;
            for (ServiceOrderDO order : entry.getValue()) {
                AdviserDO adviser = adviserDao.getAdviserById(order.getAdviserId());
                ApplicantDTO applicant = null;
                if (order.getApplicantId() > 0) {
                    ApplicantDO applicantDO = applicantDao.getById(order.getApplicantId());
                    if (applicantDO != null)
                        applicant = mapper.map(applicantDO, ApplicantDTO.class);
                }
                if (adviser == null || applicant == null)
                    continue;

                applicant = buildApplicant(applicant, order.getId(), order.getNutCloud(), order.getInformation());
                ServiceOrderMailDetail mailDetail = getServiceOrderMailDetail(order, "新任务提醒:");
                if (title == null) {
                    title = mailDetail.getTitle();
                    if ("VISA".equalsIgnoreCase(order.getType())) {
                        ServiceAssessDO assess = serviceAssessDao.seleteAssessById(order.getServiceAssessId());
                        if (assess != null)
                            title = StringUtil.merge(title, " -", assess.getName());
                    }
                }

                content.append("<br/><br/>订单号:").append(order.getId())
                        .append("<br/>服务类型:").append(mailDetail.getType()).append(mailDetail.getDetail())
                        .append("/顾问:").append(adviser.getName()).append("/文案:").append(official.getName())
                        .append("<br/>属性:").append(getPeopleTypeStr(order.getPeopleType()))
                        .append("<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=")
                        .append(order.getId())
                        .append("<br/>用户信息:").append(formatReviewMailUserInfo(mailDetail.getUser()))
                        .append("<br/>客户基本信息:").append(applicant.getContent())
                        .append("<br/>备注:").append(order.getRemarks())
                        .append("<br/>驳回原因:").append(order.getRefuseReason())
                        .append("<br/>创建时间:").append(order.getGmtCreate())
                        .append(mailDetail.getServiceOrderUrl());
                includedOrderCount++;
            }

            if (includedOrderCount > 0)
                sendMail(official.getEmail() + ",maggie@zhinanzhen.org", title, content.toString());
        }
    }

    @Deprecated
    public void sendRemind(int id, String adviserState, String maraState, String officialState) {
        ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(id);
        if (ObjectUtil.isNotNull(serviceOrderDo)) {
            ServiceAssessDO assessDO = serviceAssessDao.seleteAssessById(serviceOrderDo.getServiceAssessId());
            if (serviceOrderDo != null) {
                ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDo, "新任务提醒:");
                UserDO user = serviceOrderMailDetail.getUser();
                AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
                OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
                ApplicantDTO applicantDto = null;
                if (serviceOrderDo.getApplicantId() > 0)
                    applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
                applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                        serviceOrderDo.getInformation());
                Date date = serviceOrderDo.getGmtCreate();
                if (adviserDo != null && officialDo != null && applicantDto != null) {
                    if ("REVIEW".equals(maraState) || "WAIT".equals(maraState)) {
                        MaraDO maraDo = maraDao.getMaraById(serviceOrderDo.getMaraId());
                        if (maraDo != null)
                            sendMail(maraDo.getEmail(), serviceOrderMailDetail.getTitle(), StringUtil.merge("亲爱的",
                                    maraDo.getName(), ":<br/>您有一条新的服务订单任务请及时处理。<br/>订单号:", id, "<br/>服务类型:",
                                    serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(),
                                    "/顾问:" + adviserDo.getName() + "/文案:" + officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(),
                                    "<br/>创建时间:", date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                    }
                    if ("VISA".equalsIgnoreCase(serviceOrderDo.getType()) && "FINISH".equals(maraState)) {
                        String _title = StringUtil.merge("MARA审核通过提醒:", getApplicantName(applicantDto), "/签证");
                        // 发送给顾问
                        sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                                "您的订单已经审核完成请查看并进行下一步操作。<br/>如有尾款请联系客户立即支付，避免影响文案提交申请。<br/>订单号:", serviceOrderDo.getId(),
                                "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:",
                                officialDo.getName(), "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()),
                                "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                                serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:",
                                date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                        // 发送给文案
                        sendMail(officialDo.getEmail(), _title, StringUtil.merge("亲爱的:", officialDo.getName(),
                                "<br/>", "您的订单已经审核完成请查看并进行下一步操作。<br>订单号:", serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:",
                                getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(), "<br/>备注:",

                                serviceOrderDo.getRemarks(), "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:",
                                date, "<br/>", serviceOrderMailDetail.getServiceOrderUrl()));
                        // 写入审核时间
                        if (serviceOrderDo.getMaraApprovalDate() == null)
                            serviceOrderDo.setMaraApprovalDate(new Date());
                    }
                    if ("REVIEW".equals(adviserState)) { // 给文案发邮件提醒，这时adviserState为REVIEW,officialState为NULL
                        String title = ("VISA".equalsIgnoreCase(serviceOrderDo.getType()) && assessDO != null) ? StringUtil.merge
                                (serviceOrderMailDetail.getTitle(), " -", assessDO.getName()) : serviceOrderMailDetail.getTitle();
                        sendMail(officialDo.getEmail() + ",maggie@zhinanzhen.org", title,
                                StringUtil.merge("亲爱的", officialDo.getName(), ":<br/>您有一条新的服务订单任务请及时处理。<br/>订单号:", id,
                                        "<br/>服务类型:", serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(),
                                        "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                        getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(),
                                        "<br/>用户信息:", formatReviewMailUserInfo(user), "<br/>客户基本信息:", applicantDto.getContent(),

                                        "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                        serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                        serviceOrderMailDetail.getServiceOrderUrl()));
                        // 写入文案审核时间
                        if (serviceOrderDo.getOfficialApprovalDate() == null)
                            serviceOrderDo.setOfficialApprovalDate(new Date());
                    }
                    if ("REVIEW".equals(officialState)) { // 告诉顾问文案已经开始审核了
                        sendMail(adviserDo.getEmail(), serviceOrderMailDetail.getTitle(),
                                StringUtil.merge("亲爱的", adviserDo.getName(), ":<br/>您有一条服务订单已正在处理中。<br/>订单号:", id,
                                        "<br/>服务类型:", serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(),
                                        "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                        getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                        "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                        serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                        serviceOrderMailDetail.getServiceOrderUrl()));
                    }
                    if ("COMPLETE".equals(officialState)) {
                        if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())) {
                            String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/签证");
                            // 发送给顾问
                            sendMail(adviserDo.getEmail(), _title,
                                    StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                                            "您的订单已经申请成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:",
                                            getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(),
                                            "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                            "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                            serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                            serviceOrderMailDetail.getServiceOrderUrl()));
                            MaraDO maraDo = maraDao.getMaraById(serviceOrderDo.getMaraId());
                            if (maraDo != null) {
                                // 发送给MARA
                                sendMail(maraDo.getEmail(), _title, StringUtil.merge("亲爱的:", maraDo.getName(),
                                        "<br/>", "您的订单已经申请成功，请检查并进行下一步操作。<br>订单号:", serviceOrderDo.getId(),
                                        "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:", adviserDo.getName(), "/文案:",
                                        officialDo.getName(), "<br/>属性:", getPeopleTypeStr(serviceOrderDo.getPeopleType()),
                                        "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:",
                                        applicantDto.getContent(), "<br/>备注:", serviceOrderDo.getRemarks(),
                                        "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                        serviceOrderMailDetail.getServiceOrderUrl()));
                            }

                        }

                        if ("OVST".equalsIgnoreCase(serviceOrderDo.getType())) {
                            String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/留学");
                            // 发送给顾问
                            SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDo.getSchoolId());
                            if (schoolDo != null)
                                sendMail(adviserDo.getEmail(), _title,
                                        StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                                                "您的订单已经申请成功等待coe支付，请检查并进行下一步操作。<br>订单号:", serviceOrderDo.getId(),
                                                "<br/>服务类型:留学/申请人名称:", getApplicantName(applicantDto), "/学校:", schoolDo.getName(), "/专业:",
                                                schoolDo.getSubject(), "/顾问:", adviserDo.getName(), "/文案:",
                                                officialDo.getName(), "<br/>属性:",
                                                getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:",

                                                applicantDto.getContent(), "<br/>备注:", serviceOrderDo.getRemarks(),
                                                "<br/>驳回原因:", serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                                serviceOrderMailDetail.getServiceOrderUrl()));
                        }

                    }
                    if ("PAID".equals(adviserState)) {
                        // 写入会计审核时间
                        if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())
                                || "SIV".equalsIgnoreCase(serviceOrderDo.getType())
                                || "NSV".equalsIgnoreCase(serviceOrderDo.getType()))
                            visaDao.listVisaByServiceOrderId(serviceOrderDo.getId()).forEach(visaDo -> {
                                if (visaDo.getKjApprovalDate() == null) {
                                    visaDo.setKjApprovalDate(new Date());
                                    visaDao.updateVisa(visaDo);
                                }
                            });
                        if ("OVST".equalsIgnoreCase(serviceOrderDo.getType())) {
                            commissionOrderDao.listCommissionOrderByServiceOrderId(serviceOrderDo.getId())
                                    .forEach(commissionOrderDo -> {
                                        if (commissionOrderDo.getKjApprovalDate() == null) {
                                            commissionOrderDo.setKjApprovalDate(new Date());
                                            commissionOrderDao.updateCommissionOrder(commissionOrderDo);
                                        }
                                    });
                            if ("PAID".equals(officialState)) {
                                String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/留学");
                                // 发送给顾问
                                SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDo.getSchoolId());
                                if (schoolDo != null)
                                    sendMail(adviserDo.getEmail(), _title, StringUtil.merge("亲爱的:",
                                            adviserDo.getName(), "<br/>", "您的订单已经申请成功coe支付成功，请检查并进行下一步操作。<br>订单号:",
                                            serviceOrderDo.getId(), "<br/>服务类型:留学/申请人名称:", getApplicantName(applicantDto), "/学校:",
                                            schoolDo.getName(), "/专业:", schoolDo.getSubject(), "/顾问:", adviserDo.getName(),
                                            "/文案:", officialDo.getName(), "<br/>属性:",
                                            getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                            "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                            serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                            serviceOrderMailDetail.getServiceOrderUrl()));
                            }
                        }
                    }
                    LOG.info("修改服务订单(serviceOrderDo=" + serviceOrderDo + ")...");
                    serviceOrderDao.updateServiceOrder(serviceOrderDo);
                }
            }
        }
    }

    @Deprecated
    public void sendRemind2(int id, String adviserState, String maraState, String officialState) {
        ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(id);
        if (serviceOrderDo != null) {
            ServiceOrderMailDetail serviceOrderMailDetail = getServiceOrderMailDetail(serviceOrderDo, "订单驳回提醒:");
            UserDO user = serviceOrderMailDetail.getUser();
            AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
            OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
            ApplicantDTO applicantDto = null;
            if (serviceOrderDo.getApplicantId() > 0)
                applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
            applicantDto = buildApplicant(applicantDto, serviceOrderDo.getId(), serviceOrderDo.getNutCloud(),
                    serviceOrderDo.getInformation());
            Date date = serviceOrderDo.getGmtCreate();
            if (adviserDo != null && officialDo != null && applicantDto != null) {
                if ("REVIEW".equals(adviserState)) {
                    // 发送给顾问
                    sendMail(adviserDo.getEmail(), serviceOrderMailDetail.getTitle(),
                            StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>", "您的订单已被驳回。<br>订单号:",
                                    serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                    serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                    serviceOrderMailDetail.getServiceOrderUrl()));
                }
                if ("REVIEW".equals(officialState)) {
                    // 发送给文案
                    sendMail(officialDo.getEmail(), serviceOrderMailDetail.getTitle(),
                            StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>", "您的订单已被驳回。<br>订单号:",
                                    serviceOrderDo.getId(), "<br/>服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                    serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                    serviceOrderMailDetail.getServiceOrderUrl()));
                }
                if ("PENDING".equals(adviserState)) { // 文案驳回
                    sendMail(adviserDo.getEmail(), serviceOrderMailDetail.getTitle(),
                            StringUtil.merge("亲爱的", adviserDo.getName(), ":<br/>您有一条服务订单已被驳回。<br/>订单号:", id,
                                    "<br/>服务类型:", serviceOrderMailDetail.getType(), serviceOrderMailDetail.getDetail(),
                                    "/顾问:", adviserDo.getName(), "/文案:", officialDo.getName(), "<br/>属性:",
                                    getPeopleTypeStr(serviceOrderDo.getPeopleType()), "<br/>客户的资料地址: https://yongjinbiao.zhinanzhen.org/webroot_new/attachments/serviceOrder/get?id=", serviceOrderDo.getId(), "<br/>客户基本信息:", applicantDto.getContent(),

                                    "<br/>备注:", serviceOrderDo.getRemarks(), "<br/>驳回原因:",
                                    serviceOrderDo.getRefuseReason(), "<br/>创建时间:", date, "<br/>",
                                    serviceOrderMailDetail.getServiceOrderUrl()));
                }
                LOG.info("修改服务订单(serviceOrderDo=" + serviceOrderDo + ")....");
                serviceOrderDao.updateServiceOrder(serviceOrderDo);
            }
        }
    }

    private String formatReviewMailUserInfo(UserDO user) {
        return user == null ? "" : HtmlUtils.htmlEscape(StringUtils.defaultString(user.getName())) + "@" + user.getId();
    }

    private ServiceOrderMailDetail getServiceOrderMailDetail(ServiceOrderDO serviceOrderDo, String title) {
        ServiceOrderMailDetail serviceOrderMailDetail = new ServiceOrderMailDetail();
        String type = "";
        String detail = "";
        serviceOrderMailDetail.setServiceOrderUrl(
                "<br/><a href='https://yongjinbiao.zhinanzhen.org/webroot_new/serviceorderdetail/id?"
                        + serviceOrderDo.getId() + "'>服务订单详情</a>");
        UserDO user = userDao.getUserById(serviceOrderDo.getUserId());
        ApplicantDTO applicantDto = null;
        if (serviceOrderDo.getApplicantId() > 0)
            applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
        if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "签证";
            if (applicantDto != null)
                detail += "/申请人名称:" + getApplicantName(applicantDto);
            ServiceDO service = serviceDao.getServiceById(serviceOrderDo.getServiceId());
            if (service != null) {
                detail += "/类型:" + service.getName() + "(" + service.getCode() + ")";
                String servicePackageType = "";
                if (serviceOrderDo.getServicePackageId() != 0 && serviceOrderDo.getServicePackageId() > 0) {
                    ServicePackageDO servicePackageDO = servicePackageDao.getById(serviceOrderDo.getServicePackageId());
                    String typeTmp = servicePackageDO.getType();
                    servicePackageType = "-" + typeTmp;
                    if ("独立技术移民".equalsIgnoreCase(service.getName()) && "EOI".equals(typeTmp)) {
                        ServiceDO serviceById = serviceDao.getServiceById(servicePackageDO.getServiceId());
                        servicePackageType += "-" + serviceById.getCode();
                    }
                }
                type += "(" + service.getCode() + servicePackageType + ")";

                if (serviceOrderDo.getServicePackageId() > 0) {
                    ServicePackageDO servicePackageDo = servicePackageDao.getById(serviceOrderDo.getServicePackageId());
                    if (servicePackageDo != null) {
                        String _type = servicePackageDo.getType();
                        if ("CA".equals(_type))
                            detail += " - 职业评估";
                        if ("EOI".equals(_type)) {
                            detail += " - EOI";
                            if ("独立技术移民".equalsIgnoreCase(service.getName())) {
                                ServiceDO serviceById = serviceDao.getServiceById(servicePackageDo.getServiceId());
                                detail += " - " + serviceById.getCode();
                            }
                        }
                        if ("SA".equals(_type))
                            detail += " - 学校申请";
                        if ("VA".equals(_type))
                            detail += " - 签证申请";
                        if ("ZD".equals(_type))
                            detail += " - 州担";
                        if ("TM".equals(_type))
                            detail += " - 提名";
                        if ("DB".equals(_type))
                            detail += " - 担保";
                    }
                }
                if (StringUtil.isNotEmpty(serviceOrderDo.getServiceAssessId())) {
                    ServiceAssessDO serviceAssessDo = serviceAssessDao
                            .seleteAssessById(serviceOrderDo.getServiceAssessId());
                    if (serviceAssessDo != null)
                        detail = StringUtil.merge(detail, " - ", serviceAssessDo.getName());
                }
            }
            title += getApplicantName(applicantDto) + "/" + type;
            if (StringUtil.isNotEmpty(serviceOrderDo.getUrgentState()))
                title += StringUtil.merge("[", getUrgentStateName(serviceOrderDo.getUrgentState()), "]");
        } else if ("OVST".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "留学";
            if (applicantDto != null)
                detail += "/申请人名称:" + getApplicantName(applicantDto);
            SchoolDO school = schoolDao.getSchoolById(serviceOrderDo.getSchoolId());
            if (school != null) {
                detail += "/学校:" + school.getName();
                detail += "/专业:" + school.getSubject();
            }
            title += getApplicantName(applicantDto) + "/" + type;
        } else if ("SIV".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "独立技术移民";
            title += getApplicantName(applicantDto) + "/" + type;
        } else if ("NSV".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "雇主担保";
            title += getApplicantName(applicantDto) + "/" + type;
        } else if ("MT".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "曼拓";
            title += getApplicantName(applicantDto) + "/" + type;
        } else if ("ZX".equalsIgnoreCase(serviceOrderDo.getType())) {
            type = "咨询";
            title += getApplicantName(applicantDto) + "/" + type;
        }
        serviceOrderMailDetail.setTitle(title);
        serviceOrderMailDetail.setType(type);
        serviceOrderMailDetail.setDetail(detail);
        serviceOrderMailDetail.setUser(user);
        return serviceOrderMailDetail;
    }

    @Data
    class ServiceOrderMailDetail {
        String title = "";
        String type = "";
        String detail = "";
        String serviceOrderUrl = "";
        UserDO user;
    }

    @Override
    @Deprecated
    public List<ServiceOrderReviewDTO> reviews(int serviceOrderId) throws ServiceException {
        List<ServiceOrderReviewDTO> serviceOrderReviewDtoList = new ArrayList<>();
//		List<ServiceOrderReviewDO> serviceOrderReviewDoList = serviceOrderReviewDao
//				.listServiceOrderReview(serviceOrderId, null, null, null, null, null);
//		serviceOrderReviewDoList.forEach(serviceOrderReviewDo -> serviceOrderReviewDtoList
//				.add(mapper.map(serviceOrderReviewDo, ServiceOrderReviewDTO.class)));
        return serviceOrderReviewDtoList;
    }

    @Deprecated
    private void putReviews(ServiceOrderDTO serviceOrderDto) {
//		List<ServiceOrderReviewDO> serviceOrderReviewDoList = serviceOrderReviewDao
//				.listServiceOrderReview(serviceOrderDto.getId(), null, null, null, null, null);
//		List<ServiceOrderReviewDTO> serviceOrderReviewDtoList = new ArrayList<ServiceOrderReviewDTO>();
//		serviceOrderReviewDoList
//				.forEach(review -> serviceOrderReviewDtoList.add(mapper.map(review, ServiceOrderReviewDTO.class)));
//		serviceOrderDto.setReviews(serviceOrderReviewDtoList);
//		if (serviceOrderReviewDtoList != null && serviceOrderReviewDtoList.size() > 0)
//			serviceOrderDto.setReview(serviceOrderReviewDtoList.get(0));
//		if (serviceOrderDto.getReview() != null && serviceOrderDto.getReview().getAdviserState() != null) {
//			ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(serviceOrderDto.getId());
//			serviceOrderDo.setState(serviceOrderDto.getReview().getAdviserState());
//			serviceOrderDao.updateServiceOrder(serviceOrderDo);
//		}
    }

    private ServiceOrderDTO review(int id, int adminUserId, String adviserState, String maraState, String officialState,
                                   String kjState, String type) throws ServiceException {
        ServiceOrderReviewDO serviceOrderReviewDo = new ServiceOrderReviewDO();
        serviceOrderReviewDo.setServiceOrderId(id);
        serviceOrderReviewDo.setType(type);
        serviceOrderReviewDo.setAdminUserId(adminUserId);
        if (adviserState != null)
            serviceOrderReviewDo.setAdviserState(adviserState);
        if (maraState != null)
            serviceOrderReviewDo.setMaraState(maraState);
        if (officialState != null) {
            serviceOrderReviewDo.setOfficialState(officialState);
            if ("CLOSE".equalsIgnoreCase(officialState)) {
                ServiceOrderDO serviceOrderDo = serviceOrderDao.getServiceOrderById(id);
                AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDo.getAdviserId());
                OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDo.getOfficialId());
                Date date = serviceOrderDo.getGmtCreate();
                String serviceOrderUrl = "<br/><a href='https://yongjinbiao.zhinanzhen.org/webroot/serviceorder-detail.html?id="
                        + serviceOrderDo.getId() + "'>服务订单详情</a>";
                UserDO user = userDao.getUserById(serviceOrderDo.getUserId());
                ApplicantDTO applicantDto = null;
                if (serviceOrderDo.getApplicantId() > 0)
                    applicantDto = mapper.map(applicantDao.getById(serviceOrderDo.getApplicantId()), ApplicantDTO.class);
                if ("VISA".equalsIgnoreCase(serviceOrderDo.getType())) {
                    String _title = StringUtil.merge("审核完成提醒:", getApplicantName(applicantDto), "/签证");
                    // 发送给顾问
                    sendMail(adviserDo.getEmail(), _title,
                            StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>", "您的订单已经关闭申请，请检查并进行下一步操作。<br>订单号:",
                                    serviceOrderDo.getId(), "/服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                    adviserDo.getName(), "/文案:", officialDo.getName(), "/创建时间:", date, "/备注:",
                                    serviceOrderDo.getRemarks(), "<br/>", serviceOrderUrl));
                    MaraDO maraDo = maraDao.getMaraById(serviceOrderDo.getMaraId());
                    if (maraDo != null) {
                        // 发送给MARA
                        sendMail(maraDo.getEmail(), _title,
                                StringUtil.merge("亲爱的:", maraDo.getName(), "<br/>", "您的订单已经关闭申请，请检查并进行下一步操作。<br>订单号:",
                                        serviceOrderDo.getId(), "/服务类型:签证/申请人名称:", getApplicantName(applicantDto), "/顾问:",
                                        adviserDo.getName(), "/文案:", officialDo.getName(), "/创建时间:", date, "/备注:",
                                        serviceOrderDo.getRemarks(), "<br/>", serviceOrderUrl));
                    }
                }
            }
        }
        if (kjState != null)
            serviceOrderReviewDo.setKjState(kjState);
//		serviceOrderReviewDao.addServiceOrderReview(serviceOrderReviewDo);
        return getServiceOrderById(id);
    }

    @Override
    public int addComment(ServiceOrderCommentDTO serviceOrderCommentDto) throws ServiceException {
        if (serviceOrderCommentDto == null) {
            ServiceException se = new ServiceException("serviceOrderCommentDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            ServiceOrderCommentDO serviceOrderCommentDo = mapper.map(serviceOrderCommentDto,
                    ServiceOrderCommentDO.class);
            if (serviceOrderCommentDao.add(serviceOrderCommentDo) > 0) {
                serviceOrderCommentDto.setId(serviceOrderCommentDo.getId());
                return serviceOrderCommentDo.getId();
            } else {
                return 0;
            }
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public List<ServiceOrderCommentDTO> listComment(int id) throws ServiceException {
        List<ServiceOrderCommentDTO> serviceOrderCommentDtoList = new ArrayList<>();
        List<ServiceOrderCommentDO> serviceOrderCommentDoList = new ArrayList<>();
        try {
            serviceOrderCommentDoList = serviceOrderCommentDao.list(id);
            if (serviceOrderCommentDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        for (ServiceOrderCommentDO serviceOrderCommentDo : serviceOrderCommentDoList) {
            String apList = serviceOrderCommentDo.getApList();
            if (StringUtil.isNotEmpty(apList)) {
                if ("WA".equals(apList)) {
                    serviceOrderCommentDo.setApList("文案");
                }
                if ("GW".equals(apList)) {
                    serviceOrderCommentDo.setApList("顾问");
                }
            }
            ServiceOrderCommentDTO serviceOrderCommentDto = mapper.map(serviceOrderCommentDo,
                    ServiceOrderCommentDTO.class);
            AdminUserDO adminUserDo = adminUserDao.getAdminUserById(serviceOrderCommentDo.getAdminUserId());
            if (adminUserDo != null)
                serviceOrderCommentDto.setAdminUserName(adminUserDo.getUsername());
            serviceOrderCommentDtoList.add(serviceOrderCommentDto);
        }

        Optional<ServiceOrderCommentDTO> first = serviceOrderCommentDtoList.stream()
                .filter(item -> item.getScore() > 0)
                .findFirst();
        if (first.isPresent()) {
            // 移除元素（如果它存在于列表中）
            serviceOrderCommentDtoList.remove(first.get());
            // 将元素添加到列表的开头
            serviceOrderCommentDtoList.add(0, first.get());
        }
        return serviceOrderCommentDtoList;
    }

    @Override
    public int deleteComment(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return serviceOrderCommentDao.delete(id);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int addOfficialRemarks(ServiceOrderOfficialRemarksDTO serviceOrderOfficialRemarksDto)
            throws ServiceException {
        if (serviceOrderOfficialRemarksDto == null) {
            ServiceException se = new ServiceException("serviceOrderOfficialRemarksDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            ServiceOrderOfficialRemarksDO serviceOrderOfficialRemarksDo = mapper.map(serviceOrderOfficialRemarksDto,
                    ServiceOrderOfficialRemarksDO.class);
            if (serviceOrderOfficialRemarksDao.add(serviceOrderOfficialRemarksDo) > 0)
                return serviceOrderOfficialRemarksDo.getId();
            else
                return 0;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int updateOfficialRemarks(ServiceOrderOfficialRemarksDTO serviceOrderOfficialRemarksDto)
            throws ServiceException {
        if (serviceOrderOfficialRemarksDto == null) {
            ServiceException se = new ServiceException("serviceOrderOfficialRemarksDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            if (serviceOrderOfficialRemarksDao
                    .update(mapper.map(serviceOrderOfficialRemarksDto, ServiceOrderOfficialRemarksDO.class)) > 0)
                return serviceOrderOfficialRemarksDto.getId();
            else
                return 0;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public List<ServiceOrderOfficialRemarksDTO> listOfficialRemarks(int id, int officialId) throws ServiceException {
        List<ServiceOrderOfficialRemarksDTO> serviceOrderOfficialRemarksDtoList = new ArrayList<>();
        List<ServiceOrderOfficialRemarksDO> serviceOrderOfficialRemarksDoList = new ArrayList<>();
        try {
            serviceOrderOfficialRemarksDoList = serviceOrderOfficialRemarksDao.list(officialId, id);
            if (serviceOrderOfficialRemarksDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        for (ServiceOrderOfficialRemarksDO serviceOrderOfficialRemarksDo : serviceOrderOfficialRemarksDoList)
            serviceOrderOfficialRemarksDtoList
                    .add(mapper.map(serviceOrderOfficialRemarksDo, ServiceOrderOfficialRemarksDTO.class));
        return serviceOrderOfficialRemarksDtoList;
    }

    @Override
    public Map<Integer, List<ServiceOrderOfficialRemarksDTO>> listOfficialRemarksByServiceOrderIds(List<Integer> serviceOrderIds, int officialId) throws ServiceException {
        Map<Integer, List<ServiceOrderOfficialRemarksDTO>> result = new HashMap<>();
        if (serviceOrderIds == null || serviceOrderIds.isEmpty()) {
            return result;
        }
        try {
            List<ServiceOrderOfficialRemarksDO> doList = serviceOrderOfficialRemarksDao.listByServiceOrderIds(officialId, serviceOrderIds);
            if (doList == null || doList.isEmpty()) {
                return result;
            }
            for (ServiceOrderOfficialRemarksDO remarksDO : doList) {
                ServiceOrderOfficialRemarksDTO dto = mapper.map(remarksDO, ServiceOrderOfficialRemarksDTO.class);
                result.computeIfAbsent(remarksDO.getServiceOrderId(), k -> new ArrayList<>()).add(dto);
            }
            return result;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
    }

    @Override
    public int deleteServiceOrderOfficialRemarksDTO(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return serviceOrderOfficialRemarksDao.delete(id);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public List<EachRegionNumberDTO> listServiceOrderGroupByForRegion(String type, String startOfficialApprovalDate,
                                                                      String endOfficialApprovalDate, Integer regionId) {
        List<EachRegionNumberDO> eachRegionNumberDOS = serviceOrderDao.listServiceOrderGroupByForRegion(type,
                startOfficialApprovalDate, theDateTo23_59_59(endOfficialApprovalDate), regionId);
        if (type.equalsIgnoreCase("OVST")) { //留学匹配新老学校名字
            List<EachRegionNumberDO> newSchoolEachRegionNumberList = serviceOrderDao.listOvstServiceOrderGroupByForRegion(
                    startOfficialApprovalDate, theDateTo23_59_59(endOfficialApprovalDate), regionId);
            List<EachRegionNumberDO> _list = new ArrayList<>();
            newSchoolEachRegionNumberList.forEach(numberDo -> {
                boolean contain = false;
                for (EachRegionNumberDO eachRegionNumberDO : eachRegionNumberDOS) {
                    if (numberDo.getName().equalsIgnoreCase(eachRegionNumberDO.getName()) &&
                            (numberDo.getInstiName().equalsIgnoreCase(eachRegionNumberDO.getCode())
                                    || numberDo.getInstitutionName().equalsIgnoreCase(eachRegionNumberDO.getCode())
                                    || numberDo.getInstitutionTradingName().equalsIgnoreCase(eachRegionNumberDO.getCode()))) {
                        eachRegionNumberDO.setCount(eachRegionNumberDO.getCount() + numberDo.getCount());
                        contain = true;
                        break;
                    }
                }
                if (!contain)
                    _list.add(numberDo);
            });
            if (_list.size() > 0)
                eachRegionNumberDOS.addAll(_list);
        }
        List<EachRegionNumberDTO> eachRegionNumberDTOS = new ArrayList<>();
		/*
		Set<String> codeSet = new HashSet<>();//统计一个学校下的不同专业
		eachRegionNumberDOS.forEach(eachRegionNumberDO -> {
			codeSet.add(eachRegionNumberDO.getCode());
		});
		for (String code : codeSet) {
			EachRegionNumberDTO eachRegionNumberDTO = new EachRegionNumberDTO();
			eachRegionNumberDOS.forEach(eachRegionNumberDO -> {
				if (eachRegionNumberDO.getCode().equalsIgnoreCase(code)) {
					if (eachRegionNumberDO.getName().equalsIgnoreCase("sydney")) {
						eachRegionNumberDTO.setSydney(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getSydney());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("melbourne")) {
						eachRegionNumberDTO
								.setMelbourne(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getMelbourne());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("brisbane")) {
						eachRegionNumberDTO
								.setBrisbane(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getBrisbane());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("adelaide")) {
						eachRegionNumberDTO
								.setAdelaide(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getAdelaide());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("hobart")) {
						eachRegionNumberDTO.setHobart(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getHobart());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("canberra")) {
						eachRegionNumberDTO
								.setCanberra(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getCanberra());
					} else if (eachRegionNumberDO.getName().equalsIgnoreCase("攻坚部")) {
						eachRegionNumberDTO
								.setCrucial(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getCrucial());
					} else
						eachRegionNumberDTO.setOther(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getOther());
				}
			});
			eachRegionNumberDTO.setTotal(eachRegionNumberDTO.getAdelaide() + eachRegionNumberDTO.getSydney()
					+ eachRegionNumberDTO.getBrisbane() + eachRegionNumberDTO.getCanberra()
					+ eachRegionNumberDTO.getHobart() + eachRegionNumberDTO.getMelbourne()
					+ eachRegionNumberDTO.getCrucial() + eachRegionNumberDTO.getOther());
			eachRegionNumberDTO.setName(code);
			eachRegionNumberDTOS.add(eachRegionNumberDTO);
		} */

        if (regionId != null && regionId > 0) {
            if ("VISA".equalsIgnoreCase(type)) {
                for (EachRegionNumberDO eachRegionNumberDO : eachRegionNumberDOS) {
                    if (eachRegionNumberDO.getServicePackageId() > 0) {
                        ServicePackageDO servicePackageDO = servicePackageDao.getById(eachRegionNumberDO.getServicePackageId());
                        if (ObjectUtil.isNotNull(servicePackageDO)) {
                            String servicePackageType = servicePackageDO.getType();
                            switch (servicePackageType) {
                                case "CA":
                                    servicePackageType = "职业评估";
                                    break;
                                case "EOI":
                                    servicePackageType = "EOI";
                                    break;
                                case "SA":
                                    servicePackageType = "学校申请";
                                    break;
                                case "VA":
                                    servicePackageType = "签证申请";
                                    break;
                                case "ZD":
                                    servicePackageType = "州担";
                                    break;
                                case "MAT":
                                    servicePackageType = "Matrix";
                                    break;
                                case "SBO":
                                    servicePackageType = "SBO";
                                    break;
                                case "TM":
                                    servicePackageType = "提名";
                                    break;
                                case "DB":
                                    servicePackageType = "担保";
                                    break;
                                case "ROI":
                                    servicePackageType = "ROI";
                                    break;
                                default:
                                    servicePackageType = null;
                            }
                            if (!"25".equalsIgnoreCase(eachRegionNumberDO.getServiceId())) {
                                if (eachRegionNumberDO.getServicePackageId() > 0) {
                                    if ("EOI".equalsIgnoreCase(servicePackageType)) {
                                        ServiceDO serviceById = serviceDao.getServiceById(servicePackageDO.getServiceId());
                                        eachRegionNumberDO.setCode(eachRegionNumberDO.getCode() + " - " + servicePackageType + " - " + serviceById.getCode());
                                    } else {
                                        eachRegionNumberDO.setCode(eachRegionNumberDO.getCode() + " - " + servicePackageType);
                                    }
                                }
                            }
                        }
                    }
                    if ("25".equalsIgnoreCase(eachRegionNumberDO.getServiceId())) {
                        ServicePackageDO byId = servicePackageDao.getById(eachRegionNumberDO.getServicePackageId());
                        if (ObjectUtil.isNotNull(byId)) {
                            ServiceDO serviceById = serviceDao.getServiceById(byId.getServiceId());
                            eachRegionNumberDO.setCode(eachRegionNumberDO.getCode() + " - " + serviceById.getCode());
                        }
                    }
                    EachRegionNumberDTO eachRegionNumberDTO = mapper.map(eachRegionNumberDO, EachRegionNumberDTO.class);
                    eachRegionNumberDTOS.add(eachRegionNumberDTO);
                }
            }
            if ("OVST".equalsIgnoreCase(type)) {
                for (EachRegionNumberDO eachRegionNumberDO : eachRegionNumberDOS) {
                    EachRegionNumberDTO eachRegionNumberDTO = mapper.map(eachRegionNumberDO, EachRegionNumberDTO.class);
                    eachRegionNumberDTOS.add(eachRegionNumberDTO);
                }
            }
            return eachRegionNumberDTOS;
        }

        Map<String, EachRegionNumberDTO> map = MapUtil.newHashMap();
        eachRegionNumberDOS.forEach(eachRegionNumberDO -> {
            String name = StringUtil.isNotEmpty(eachRegionNumberDO.getCode()) ? eachRegionNumberDO.getCode()
                    : eachRegionNumberDO.getInstitutionTradingName();
            if (eachRegionNumberDO.getServicePackageId() != null && eachRegionNumberDO.getServicePackageId() > 0) {
//                ServicePackageDO servicePackageDo = servicePackageDao.getById(eachRegionNumberDO.getServicePackageId());
                ServicePackageDO servicePackageDO = servicePackageDao.getById(eachRegionNumberDO.getServicePackageId());
                if (ObjectUtil.isNotNull(servicePackageDO)) {
                    String servicePackageType = servicePackageDO.getType();
                    switch (servicePackageType) {
                        case "CA":
                            servicePackageType = "职业评估";
                            break;
                        case "EOI":
                            servicePackageType = "EOI";
                            break;
                        case "SA":
                            servicePackageType = "学校申请";
                            break;
                        case "VA":
                            servicePackageType = "签证申请";
                            break;
                        case "ZD":
                            servicePackageType = "州担";
                            break;
                        case "MAT":
                            servicePackageType = "Matrix";
                            break;
                        case "SBO":
                            servicePackageType = "SBO";
                            break;
                        case "TM":
                            servicePackageType = "提名";
                            break;
                        case "DB":
                            servicePackageType = "担保";
                            break;
                        case "ROI":
                            servicePackageType = "ROI";
                            break;
                        default:
                            servicePackageType = null;
                    }
                    if (!"25".equalsIgnoreCase(eachRegionNumberDO.getServiceId())) {
                        if (eachRegionNumberDO.getServicePackageId() > 0) {
                            if ("EOI".equalsIgnoreCase(servicePackageType)) {
                                ServiceDO serviceById = serviceDao.getServiceById(servicePackageDO.getServiceId());
                                name = eachRegionNumberDO.getCode() + " - " + servicePackageType + " - " + serviceById.getCode();
                            } else {
                                name = eachRegionNumberDO.getCode() + " - " + servicePackageType;
                            }
                        }
                    }
                }
                if ("25".equalsIgnoreCase(eachRegionNumberDO.getServiceId())) {
                    ServicePackageDO byId = servicePackageDao.getById(eachRegionNumberDO.getServicePackageId());
                    if (ObjectUtil.isNotNull(byId)) {
                        ServiceDO serviceById = serviceDao.getServiceById(byId.getServiceId());
                        name = eachRegionNumberDO.getCode() + " - " + serviceById.getCode();
                    }
                }
            }
            EachRegionNumberDTO eachRegionNumberDTO = new EachRegionNumberDTO();
            if (map.containsKey(name))
                eachRegionNumberDTO = map.get(name);
            if (eachRegionNumberDO.getName().equalsIgnoreCase("sydney")) {
                eachRegionNumberDTO.setSydney(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getSydney());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("melbourne")) {
                eachRegionNumberDTO
                        .setMelbourne(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getMelbourne());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("brisbane")) {
                eachRegionNumberDTO
                        .setBrisbane(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getBrisbane());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("adelaide")) {
                eachRegionNumberDTO
                        .setAdelaide(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getAdelaide());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("hobart")) {
                eachRegionNumberDTO.setHobart(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getHobart());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("canberra")) {
                eachRegionNumberDTO
                        .setCanberra(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getCanberra());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("攻坚部")) {
                eachRegionNumberDTO
                        .setCrucial(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getCrucial());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("cis")) {
                eachRegionNumberDTO
                        .setCis(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getCis());
            }
            else if (eachRegionNumberDO.getName().equalsIgnoreCase("青岛")) {
                eachRegionNumberDTO
                        .setQD(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getQD());
            }
            else if (eachRegionNumberDO.getName().equalsIgnoreCase("北京")) {
                eachRegionNumberDTO
                        .setBJ(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getBJ());
            } else if (eachRegionNumberDO.getName().equalsIgnoreCase("厦门")) {
                eachRegionNumberDTO
                        .setXM(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getXM());
            }
            else
                eachRegionNumberDTO.setOther(eachRegionNumberDO.getCount() + eachRegionNumberDTO.getOther());
            eachRegionNumberDTO.setTotal(eachRegionNumberDTO.getAdelaide() + eachRegionNumberDTO.getSydney()
                    + eachRegionNumberDTO.getBrisbane() + eachRegionNumberDTO.getCanberra()
                    + eachRegionNumberDTO.getHobart() + eachRegionNumberDTO.getMelbourne()
                    + eachRegionNumberDTO.getCrucial() + eachRegionNumberDTO.getOther()
                    +eachRegionNumberDTO.getCis()+eachRegionNumberDTO.getQD()+eachRegionNumberDTO.getBJ()+eachRegionNumberDTO.getXM());
            eachRegionNumberDTO.setName(name);
            eachRegionNumberDTO.setInstitutionName(eachRegionNumberDO.getInstitutionName());
            eachRegionNumberDTO.setInstitutionTradingName(eachRegionNumberDO.getInstitutionTradingName());
            map.put(name, eachRegionNumberDTO);
        });
        eachRegionNumberDTOS.addAll(map.values());

        Collections.sort(eachRegionNumberDTOS, new Comparator<EachRegionNumberDTO>() {
            @Override
            public int compare(EachRegionNumberDTO o1, EachRegionNumberDTO o2) {
                if (o1.getTotal() > o2.getTotal())
                    return -1;
                else if (o1.getTotal() < o2.getTotal())
                    return 1;
                else
                    return 0;
            }
        });
        return eachRegionNumberDTOS;
    }

    @Override
    public List<EachSubjectCountDTO> eachSubjectCount(String startOfficialApprovalDate, String endOfficialApprovalDate) {
        List<EachSubjectCountDO> eachSubjectCountDOList = serviceOrderDao.eachSubjectCount(startOfficialApprovalDate, theDateTo23_59_59(endOfficialApprovalDate));
        List<EachSubjectCountDTO> subjectCountDTOList = new ArrayList<>();
        HashSet<String> nameSet = new HashSet<>();
        eachSubjectCountDOList.forEach(eachSubjectCountDO -> {
            nameSet.add(eachSubjectCountDO.getName());
        });
        for (String name : nameSet) {
            EachSubjectCountDTO dTO = new EachSubjectCountDTO();
            dTO.setName(name);
            List<EachSubjectCountDTO.Subject> subjects = new ArrayList<>();

            eachSubjectCountDOList.forEach(eachSubjectCountDO -> {
                if (name.equalsIgnoreCase(eachSubjectCountDO.getName())) {
                    dTO.setTotal(dTO.getTotal() + eachSubjectCountDO.getNumber());
                    EachSubjectCountDTO.Subject subject = dTO.new Subject();
                    subject.setNumber(eachSubjectCountDO.getNumber());
                    subject.setSubjectName(eachSubjectCountDO.getSubject());
                    subjects.add(subject);
                }
            });
            dTO.setSubject(subjects);
            subjectCountDTOList.add(dTO);
        }
        return subjectCountDTOList;
    }

    @Override
    public List<ServiceOrderDTO> NotReviewedServiceOrder(Integer officialId, boolean thisMonth) {
        List<ServiceOrderDO> serviceOrderDOList = serviceOrderDao.NotReviewedServiceOrder(officialId, thisMonth);
        List<ServiceOrderDTO> serviceOrderDTOList = new ArrayList<>();
        copyServiceOrder(serviceOrderDOList, serviceOrderDTOList);
        return serviceOrderDTOList;
    }

    public void copyServiceOrder(List<ServiceOrderDO> serviceOrderDOList, List<ServiceOrderDTO> serviceOrderDTOList) {
        serviceOrderDOList.forEach(serviceOrderDo -> {
            ServiceOrderDTO serviceOrderDto = mapper.map(serviceOrderDo, ServiceOrderDTO.class);
            // 查询学校课程
            if (serviceOrderDto.getSchoolId() > 0) {
                SchoolDO schoolDo = schoolDao.getSchoolById(serviceOrderDto.getSchoolId());
                if (schoolDo != null)
                    serviceOrderDto.setSchool(mapper.map(schoolDo, SchoolDTO.class));
            }
            // 查询Subagency
            if (serviceOrderDto.getSubagencyId() > 0) {
                SubagencyDO subagencyDo = subagencyDao.getSubagencyById(serviceOrderDto.getSubagencyId());
                if (subagencyDo != null)
                    serviceOrderDto.setSubagency(mapper.map(subagencyDo, SubagencyDTO.class));
            }
            // 查询服务
            ServiceDO serviceDo = serviceDao.getServiceById(serviceOrderDto.getServiceId());
            if (serviceDo != null)
                serviceOrderDto.setService(mapper.map(serviceDo, ServiceDTO.class));
            // 查询服务包类型
            if (serviceOrderDto.getServicePackageId() > 0) {
                ServicePackageDO servicePackageDo = servicePackageDao.getById(serviceOrderDto.getServicePackageId());
                if (servicePackageDo != null)
                    serviceOrderDto.setServicePackage(mapper.map(servicePackageDo, ServicePackageDTO.class));
            }
            // 查询收款方式
            ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(serviceOrderDto.getReceiveTypeId());
            if (receiveTypeDo != null)
                serviceOrderDto.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
            // 查询用户
            UserDO userDo = userDao.getUserById(serviceOrderDto.getUserId());
            if (userDo != null)
                serviceOrderDto.setUser(mapper.map(userDo, UserDTO.class));
            // 查询Mara
            MaraDO maraDo = maraDao.getMaraById(serviceOrderDto.getMaraId());
            if (maraDo != null)
                serviceOrderDto.setMara(mapper.map(maraDo, MaraDTO.class));
            // 查询顾问
            AdviserDO adviserDo = adviserDao.getAdviserById(serviceOrderDto.getAdviserId());
            if (adviserDo != null)
                serviceOrderDto.setAdviser(mapper.map(adviserDo, AdviserDTO.class));
            // 查询顾问2
            if (serviceOrderDto.getAdviserId2() > 0) {
                AdviserDO adviserDo2 = adviserDao.getAdviserById(serviceOrderDto.getAdviserId2());
                if (adviserDo2 != null)
                    serviceOrderDto.setAdviser2(mapper.map(adviserDo2, AdviserDTO.class));
            }
            // 查询文案
            OfficialDO officialDo = officialDao.getOfficialById(serviceOrderDto.getOfficialId());
            if (officialDo != null)
                serviceOrderDto.setOfficial(mapper.map(officialDo, OfficialDTO.class));
            // 查询文案Tag
            OfficialTagDO officialTagDo = officialTagDao.getOfficialTagByServiceOrderId(serviceOrderDto.getId());
            if (officialTagDo != null)
                serviceOrderDto.setOfficialTag(mapper.map(officialTagDo, OfficialTagDTO.class));
            // 查询子服务
            if (serviceOrderDto.getParentId() <= 0) {
                List<ChildrenServiceOrderDTO> childrenServiceOrderList = new ArrayList<>();
                List<ServiceOrderDO> list = serviceOrderDao.listByParentId(serviceOrderDto.getId());
                list.forEach(serviceOrder -> {
                    ChildrenServiceOrderDTO childrenServiceOrderDto = mapper.map(serviceOrder,
                            ChildrenServiceOrderDTO.class);
                    ServicePackageDO servicePackageDo = servicePackageDao
                            .getById(childrenServiceOrderDto.getServicePackageId()); // TODO:
                    if (servicePackageDo != null)
                        childrenServiceOrderDto.setServicePackageType(servicePackageDo.getType());
                    childrenServiceOrderList.add(childrenServiceOrderDto);
                });
                serviceOrderDto.setChildrenServiceOrders(childrenServiceOrderList);
            }

            List<Integer> cIds = new ArrayList<>();
//			List<VisaDO> visaList = visaDao.listVisaByServiceOrderId(serviceOrderDo.getId());
//			if (visaList != null && visaList.size() > 0) {
//				for (VisaDO visaDo : visaList)
//					cIds.add(visaDo.getId());
//			}
//			List<CommissionOrderDO> commissionOrderList = commissionOrderDao
//					.listCommissionOrderByServiceOrderId(serviceOrderDto.getId());
//			if (commissionOrderList != null && commissionOrderList.size() > 0) {
//				for (CommissionOrderDO commissionOrderDo : commissionOrderList)
//					cIds.add(commissionOrderDo.getId());
//			}
            serviceOrderDto.setCIds(cIds);
//			serviceOrderDto.setVisaDOList(visaList);

            if (serviceOrderDto.getApplicantId() > 0) {
                ApplicantDO applicantDo = applicantDao.getById(serviceOrderDto.getApplicantId());
                if (applicantDo != null) {
                    ApplicantDTO applicantDto = mapper.map(applicantDo, ApplicantDTO.class);
                    applicantDto = buildApplicant(applicantDto, serviceOrderDto.getId(), serviceOrderDto.getNutCloud(),
                            serviceOrderDto.getInformation());
//                    serviceOrderDto.setApplicantId(applicantDto.getId());
                    serviceOrderDto.setApplicant(applicantDto);
                } else {
                    // 申请人记录已不存在（脏数据/被删），兜底空对象，避免前端读取 applicant.id 报错
                    serviceOrderDto.setApplicant(new ApplicantDTO());
                }
            } else {
                // applicantId 为 0（父订单/管理订单）时同样返回空对象，避免前端空指针
                serviceOrderDto.setApplicant(new ApplicantDTO());
            }


            serviceOrderDTOList.add(serviceOrderDto);
            // 查询职业名称
            ServiceAssessDO serviceAssessDO = serviceAssessDao.seleteAssessById(serviceOrderDto.getServiceAssessId());
            if (serviceAssessDO != null)
                serviceOrderDto.setServiceAssessDO(serviceAssessDO);
        });
    }

    @Override
    public Integer caseCount(Integer officialId, String days, String state) {
        return serviceOrderDao.caseCount(officialId, days, state);
    }

    @Override
    public List<AdviserServiceCountDTO> listServiceOrderToAnalysis(List<String> typeList, int month, List<String> regionIdList) {
        List<AdviserServiceCountDO> adviserServiceCounts = serviceOrderDao.listServiceOrderToAnalysis(typeList, month, regionIdList);
        List<AdviserServiceCountDTO> adviserServiceCountTs = new ArrayList<>();
        Set<Integer> adviserIdSet = adviserServiceCounts.stream().map(AdviserServiceCountDO::getAdviserId).collect(Collectors.toSet());

        adviserIdSet.forEach(id -> {
            AdviserServiceCountDTO adviserServiceCountDTO = new AdviserServiceCountDTO();
            AdviserDO adviserDO = adviserDao.getAdviserById(id);
            if (adviserDO != null)
                adviserServiceCountDTO.setAdviserName(adviserDO.getName());
            List<AdviserServiceDetail> details = new ArrayList<>();
            for (AdviserServiceCountDO adviserServiceCountDO : adviserServiceCounts) {
                adviserServiceCountDTO.setRegionName(adviserServiceCountDO.getRegionName());
                if (adviserServiceCountDO.getAdviserId() == id) {
                    AdviserServiceDetail adviserServiceDetail = new AdviserServiceDetail(adviserServiceCountDO.getCount());
                    if (adviserServiceCountDO.getSchoolId() > 0) {    //留学
                        SchoolDO schoolDO = schoolDao.getSchoolById(adviserServiceCountDO.getSchoolId());
                        adviserServiceDetail.setServiceName("留学-" + schoolDO != null ? schoolDO.getName() : "");
                    }
                    if (adviserServiceCountDO.getServiceId() > 0) {    //独立技术子项目
                        String str = "";
                        ServiceDO serviceDO = serviceDao.getServiceById(adviserServiceCountDO.getServiceId());
                        str = serviceDO != null ? (serviceDO.getName() + "-" + serviceDO.getCode()) : "";
                        if (adviserServiceCountDO.getServicePackageId() > 0) {
                            ServicePackageDO servicePackageDO = servicePackageDao.getById(adviserServiceCountDO.getServicePackageId());
                            str = str + "-" + (servicePackageDO != null ? getTypeStrOfServicePackageDTO(servicePackageDO.getType()) : "");
                        }
                        adviserServiceDetail.setServiceName(str);
                    }
                    if ("ZX".equals(adviserServiceCountDO.getType())) {
                        ServiceDO serviceDO = serviceDao.getServiceById(adviserServiceCountDO.getServiceId());
                        adviserServiceDetail.setServiceName(serviceDO != null ? "咨询" + serviceDO.getCode() : "");
                    }

                    details.add(adviserServiceDetail);
                }
            }
            adviserServiceCountDTO.setDetails(details);
            adviserServiceCountTs.add(adviserServiceCountDTO);
        });
        return adviserServiceCountTs;
    }

    @Override
    public List<VisaDO> getCommissionOrderList(int id) {
        List<VisaDO> list = serviceOrderDao.getCommissionOrderList(id);
        if (list == null)
            list = new ArrayList<>();
        // 前端按签证行读取申请人：applicantId 为权威字段，applicant 对象仅作旧前端展示兼容。
        int visaApplicantId = 0;
        ApplicantDTO visaApplicant = null;
        ServiceOrderDO serviceOrderDO = serviceOrderDao.getServiceOrderById(id);
        if (serviceOrderDO != null && serviceOrderDO.getApplicantId() > 0) {
            visaApplicantId = serviceOrderDO.getApplicantId();
            ApplicantDO applicantDo = applicantDao.getById(serviceOrderDO.getApplicantId());
            if (applicantDo != null)
                visaApplicant = mapper.map(applicantDo, ApplicantDTO.class);
        }
        if (visaApplicant == null)
            visaApplicant = new ApplicantDTO();
        for (VisaDO visa : list) {
            // SQL 已带出 so.applicant_id（applicantId），缺失时用服务订单的申请人兜底。
            if (visa.getApplicantId() <= 0)
                visa.setApplicantId(visaApplicantId);
            visa.setApplicant(visaApplicant);
            // 查询收款方式
            ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(visa.getReceiveTypeId());
            if (receiveTypeDo != null) {
                visa.setReceiveTypeDTO(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
            }
            ServicePackagePriceDO byServiceId = servicePackagePriceDAO.getByServiceId(visa.getServiceId());
            if (byServiceId != null) {
                visa.setMaxPrice(byServiceId.getMaxPrice());
            }
            RefundDO refundByVisaId = refundDAO.getRefundByVisaId(visa.getId());
            if (refundByVisaId != null) {
                OfficialDO officialById = officialDao.getOfficialById(refundByVisaId.getOfficialId());
                if (officialById != null) {refundByVisaId.setOfficialName(officialById.getName());}
                AdviserDO adviserById = adviserDao.getAdviserById(refundByVisaId.getAdviserId());
                if (adviserById != null) {refundByVisaId.setAdviserName(adviserById.getName());}
                MaraDO maraById = maraDao.getMaraById(refundByVisaId.getMaraId());
                if (maraById!= null) {refundByVisaId.setMaraName(maraById.getName());}
                UserDO userById = userDao.getUserById(refundByVisaId.getUserId());
                if (userById!= null) {refundByVisaId.setUserName(userById.getName());}
                int refundDetailId = refundByVisaId.getRefundDetailId();
                if (refundByVisaId.getRefundDetail() == null) {
                    switch (refundDetailId) {
                        case 1:
                            refundByVisaId.setRefundDetail("业务未成功办理，客户要求退款");
                            break;
                        case 2:
                            refundByVisaId.setRefundDetail("客户取消业务");
                            break;
                        case 3:
                            refundByVisaId.setRefundDetail("押金退款");
                            break;
                        case 4:
                            refundByVisaId.setRefundDetail("referfee");
                            break;
                        case 5:
                            refundByVisaId.setRefundDetail("Subagent结算");
                            break;
                        case 6:
                            refundByVisaId.setRefundDetail("返佣");
                            break;
                        case 7:
                            refundByVisaId.setRefundDetail("客户转错钱,全款退还");
                            break;
                    }
                }
                visa.setRefundDO(refundByVisaId);
            }
        }
        return list;
    }


    @Override
    public List<ServiceOrderDTO> OfficialHandoverServiceOrder(Integer officialId) {
        List<ServiceOrderDO> list = serviceOrderDao.OfficialHandoverServiceOrder(officialId);
        List<ServiceOrderDTO> servicePackageDTOArrayList = new ArrayList<>();
        list.forEach(s -> {
            ServiceOrderDTO serviceOrderDTO = mapper.map(s, ServiceOrderDTO.class);
            if (s.getServicePackageId() > 0) {
                ServicePackageDO servicePackageDo = servicePackageDao.getById(s.getServicePackageId());
                if (servicePackageDo != null)
                    serviceOrderDTO.setServicePackage(mapper.map(servicePackageDo, ServicePackageDTO.class));
            }
            servicePackageDTOArrayList.add(serviceOrderDTO);
        });

        return servicePackageDTOArrayList;
    }
    
	@Override
	public List<ServiceOrderDTO> listServiceOrderByApplicantParentId(Integer applicantParentId)
			throws ServiceException {
		List<ServiceOrderDTO> serviceOrderDtoList = new ArrayList<>();
		List<ServiceOrderDO> serviceOrderDoList = new ArrayList<>();
		try {
			serviceOrderDoList = serviceOrderDao.listByApplicantParentId(applicantParentId);
			if (serviceOrderDoList == null)
				return null;
		} catch (Exception e) {
			ServiceException se = new ServiceException(e);
			se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
			throw se;
		}
		for (ServiceOrderDO serviceOrderDo : serviceOrderDoList)
			serviceOrderDtoList.add(mapper.map(serviceOrderDo, ServiceOrderDTO.class));
		return serviceOrderDtoList;
    }

    @Override
    public void updateOfficial(Integer serviceOrderId, Integer officialId, Integer newOfficialId) {
        serviceOrderDao.updateOffice(newOfficialId, serviceOrderId);
        officialHandoverLogDao.add(serviceOrderId, officialId, newOfficialId);
    }

    @Override
    public ViewBalanceDTO viewBalance(Integer userId) {
        List<ServiceOrderDO> serviceOrderDOS = serviceOrderDao.listServiceOrder(null, null, null, null, null, null, null,
                null, null, null, null,
                null, null, null,
                null, null, null, null, null, userId,
                null, null, null, null, null, null
                , null, null, null, null, null
                , null, null, null, null, 0, 9999, null, null, null, null, null, null, null);
        for (ServiceOrderDO serviceOrderDO : serviceOrderDOS) {
            if ("CNY".equalsIgnoreCase(serviceOrderDO.getCurrency())) {
                serviceOrderDO.setPerAmount(serviceOrderDO.getPerAmount() / serviceOrderDO.getExchangeRate());
            }
        }
        ViewBalanceDTO viewBalanceDTO = new ViewBalanceDTO();
        double sumVisaReceivable = serviceOrderDOS.stream().filter(ServiceOrderDO -> !"OVST".equals(ServiceOrderDO.getType())).filter(ServiceOrderDO::isPay).filter(ServiceOrderDO -> ServiceOrderDO.getBindingOrder() == null).filter(ServiceOrderDO -> ServiceOrderDO.getApplicantParentId() == 0).mapToDouble(ServiceOrderDO::getPerAmount).sum();
        double sumVisaReceivableTmp = serviceOrderDOS.stream().filter(ServiceOrderDO -> !"OVST".equals(ServiceOrderDO.getType())).filter(ServiceOrderDO -> ServiceOrderDO.getApplicantParentId() == 0).filter(ServiceOrderDO -> !ServiceOrderDO.isPay()).mapToDouble(ServiceOrderDO::getReceivable).sum();
        viewBalanceDTO.setVisaAggregateAmount(sumVisaReceivable / 1.1);
        viewBalanceDTO.setFreeOrderExpenditure(sumVisaReceivableTmp / 1.1);
        viewBalanceDTO.setAvailableBalance((sumVisaReceivable - sumVisaReceivableTmp) / 1.1);
        List<ServiceOrderDO> ovstServiceOrderList = serviceOrderDOS.stream().filter(ServiceOrderDO -> "OVST".equals(ServiceOrderDO.getType())).filter(ServiceOrderDO::isPay).collect(Collectors.toList());
        List<ServiceOrderDO> ovstServiceOrderListNoPay = serviceOrderDOS.stream().filter(ServiceOrderDO -> "OVST".equals(ServiceOrderDO.getType())).filter(ServiceOrderDO -> !ServiceOrderDO.isPay()).collect(Collectors.toList());
        double ovstAdvanceReceipts = 0.00;
        double ovstUnpaidAmount = 0.00;
        for (ServiceOrderDO a : ovstServiceOrderList) {
            CommissionOrderListDO commissionOrderById = commissionOrderDAO.getCommissionOrderById(a.getId());
            CommissionOrderTempDO commissionOrderTempByServiceOrderId = commissionOrderTempDAO.getCommissionOrderTempByServiceOrderId(a.getId());
            if (ObjectUtil.isNotNull(commissionOrderTempByServiceOrderId)) {
                ovstAdvanceReceipts += commissionOrderTempByServiceOrderId.getExpectAmount();
            }
            if (ObjectUtil.isNotNull(commissionOrderById) && commissionOrderById.getReceiveDate() != null) {
                ovstAdvanceReceipts += commissionOrderById.getExpectAmount();
            }
            if (ObjectUtil.isNotNull(commissionOrderById) && commissionOrderById.getReceiveDate() == null) {
                ovstUnpaidAmount += commissionOrderById.getExpectAmount();
            }
        }
        for (ServiceOrderDO a : ovstServiceOrderListNoPay) {
            CommissionOrderListDO commissionOrderById = commissionOrderDAO.getCommissionOrderById(a.getId());
            CommissionOrderTempDO commissionOrderTempByServiceOrderId = commissionOrderTempDAO.getCommissionOrderTempByServiceOrderId(a.getId());
            if (ObjectUtil.isNotNull(commissionOrderTempByServiceOrderId)) {
                ovstAdvanceReceipts += commissionOrderTempByServiceOrderId.getExpectAmount();
            }
            if (ObjectUtil.isNotNull(commissionOrderById) && commissionOrderById.getReceiveDate() != null) {
                ovstAdvanceReceipts += commissionOrderById.getExpectAmount();
            }
            if (ObjectUtil.isNotNull(commissionOrderById) && commissionOrderById.getReceiveDate() == null) {
                ovstUnpaidAmount += commissionOrderById.getExpectAmount();
            }
        }
        viewBalanceDTO.setOvstAdvanceReceipts(ovstAdvanceReceipts);
        viewBalanceDTO.setOvstUnpaidAmount(ovstUnpaidAmount);
        // 保留两位小数
        Double bigDecimalAvailableBalance = BigDecimal.valueOf(viewBalanceDTO.getAvailableBalance()).setScale(2, BigDecimal.ROUND_HALF_UP).doubleValue();
        Double bigDecimalFreeOrderExpenditure = BigDecimal.valueOf(viewBalanceDTO.getFreeOrderExpenditure()).setScale(2, BigDecimal.ROUND_HALF_UP).doubleValue();
        Double bigDecimalOvstAdvanceReceipts = BigDecimal.valueOf(viewBalanceDTO.getOvstAdvanceReceipts()).setScale(2, BigDecimal.ROUND_HALF_UP).doubleValue();
        Double bigDecimalOvstUnpaidAmount = BigDecimal.valueOf(viewBalanceDTO.getOvstUnpaidAmount()).setScale(2, BigDecimal.ROUND_HALF_UP).doubleValue();
        Double bigDecimalVisaAggregateAmount = BigDecimal.valueOf(viewBalanceDTO.getVisaAggregateAmount()).setScale(2, BigDecimal.ROUND_HALF_UP).doubleValue();
        viewBalanceDTO.setAvailableBalance(bigDecimalAvailableBalance);
        viewBalanceDTO.setFreeOrderExpenditure(bigDecimalFreeOrderExpenditure);
        viewBalanceDTO.setOvstAdvanceReceipts(bigDecimalOvstAdvanceReceipts);
        viewBalanceDTO.setOvstUnpaidAmount(bigDecimalOvstUnpaidAmount);
        viewBalanceDTO.setVisaAggregateAmount(bigDecimalVisaAggregateAmount);
        return viewBalanceDTO;
    }

    @Override
    public List<ServiceOrderDTO> getZiServiceOrderById(int serviceOrderId) {
        return serviceOrderDao.getZiOrder(serviceOrderId);
    }

    @Override
    public List<Integer> listCooperationOfficial(Integer adviserId, String startCollaborationTime, String endCollaborationTime) {
        return serviceOrderDao.listCooperationOfficial(adviserId, startCollaborationTime, endCollaborationTime);
    }


    private String getPeopleTypeStr(String peopleType) {
        if ("1A".equalsIgnoreCase(peopleType))
            return "单人";
        else if ("1B".equalsIgnoreCase(peopleType))
            return "单人提配偶";
        else if ("2A".equalsIgnoreCase(peopleType))
            return "带配偶";
        else if ("XA".equalsIgnoreCase(peopleType))
            return "带孩子";
        else if ("XB".equalsIgnoreCase(peopleType))
            return "带配偶孩子";
        else if ("XC".equalsIgnoreCase(peopleType))
            return "其它";
        else
            return "未知";
    }

    private String getUrgentStateName(String urgentState) {
        if ("JJ".equalsIgnoreCase(urgentState))
            return "加急";
        if ("TSJJ".equalsIgnoreCase(urgentState))
            return "特殊加急";
        return "";
    }

    private String getTypeStrOfServicePackageDTO(String type) {
        if ("EOI".equalsIgnoreCase(type))
            return "EOI";
        else if ("CA".equalsIgnoreCase(type))
            return "职业评估";
        else if ("VA".equalsIgnoreCase(type))
            return "签证申请";
        else
            return "";
    }

    /** 前端（服务订单列表、附件页等）用 user.applicantList[0] 取申请人，
     *  而空数组 [] 在 JS 里是 truthy，会让 applicantList[0] 变成 undefined，
     *  报 "Cannot read properties of undefined (reading 'id')"。
     *  b_service_order_applicant 没有关联记录时，用服务订单的主申请人兜底，保证列表非空。 */
    private void addPrimaryApplicantFallback(List<ApplicantDTO> applicantDtoList, ServiceOrderDTO serviceOrderDto) {
        if (applicantDtoList == null || applicantDtoList.size() > 0 || serviceOrderDto.getApplicantId() <= 0)
            return;
        ApplicantDO primaryDo = applicantDao.getById(serviceOrderDto.getApplicantId());
        if (primaryDo != null) {
            List<ServiceOrderApplicantDO> list = serviceOrderApplicantDao.list(serviceOrderDto.getId(),
                    primaryDo.getId());
            if (list != null && list.size() > 0) {
                primaryDo.setFileUrl(list.get(0).getUrl());
                primaryDo.setFirstControllerContents(list.get(0).getContent());
            }
            applicantDtoList.add(mapper.map(primaryDo, ApplicantDTO.class));
        }
    }

    private ApplicantDTO buildApplicant(ApplicantDTO applicantDto, Integer serviceOrderId, String notCloud,
                                        String information) {
        if (applicantDto == null)
            return applicantDto;
        List<ServiceOrderApplicantDO> serviceOrderApplicantDoList = serviceOrderApplicantDao.list(serviceOrderId,
                applicantDto.getId());
        if (serviceOrderApplicantDoList != null && serviceOrderApplicantDoList.size() > 0
                && serviceOrderApplicantDoList.get(0) != null) {
            applicantDto.setUrl(serviceOrderApplicantDoList.get(0).getUrl());
            applicantDto.setContent(serviceOrderApplicantDoList.get(0).getContent());
        }
        if (StringUtil.isEmpty(applicantDto.getUrl()))
            applicantDto.setUrl(notCloud);
        if (StringUtil.isEmpty(applicantDto.getContent()))
            applicantDto.setContent(information);
        return applicantDto;
    }

}
