package org.zhinanzhen.b.service.impl;

import com.ikasoa.core.ErrorCodeEnum;
import com.ikasoa.core.utils.ListUtil;
import com.ikasoa.core.utils.ObjectUtil;
import com.ikasoa.core.utils.StringUtil;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.zhinanzhen.b.service.VisaPerformanceAllocation;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.config.GlobalThreadPool;
import org.zhinanzhen.b.controller.BaseCommissionOrderController.ReviewKjStateEnum;
import org.zhinanzhen.b.dao.*;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.CommissionOrderService;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.b.service.pojo.ant.Sorter;
import org.zhinanzhen.tb.dao.AdminUserDAO;
import org.zhinanzhen.tb.dao.AdviserDAO;
import org.zhinanzhen.tb.dao.RegionDAO;
import org.zhinanzhen.tb.dao.UserDAO;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.dao.pojo.RegionDO;
import org.zhinanzhen.tb.dao.pojo.UserDO;
import org.zhinanzhen.tb.service.ServiceException;
import org.zhinanzhen.tb.service.impl.BaseService;
import org.zhinanzhen.tb.service.pojo.AdviserDTO;
import org.zhinanzhen.tb.service.pojo.UserDTO;

import javax.annotation.Resource;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.stream.Collectors;

@Service("CommissionOrderService")
public class CommissionOrderServiceImpl extends BaseService implements CommissionOrderService {

    @Resource
    private UserDAO userDao;

    @Resource
    private ApplicantDAO applicantDao;

    @Resource
    private ServiceOrderApplicantDAO serviceOrderApplicantDao;

    @Resource
    private SchoolDAO schoolDao;

    @Resource
    private CommissionOrderDAO commissionOrderDao;

    @Resource
    private RefundDAO refundDao;

//	@Resource
//	private ServiceOrderReviewDAO serviceOrderReviewDao;

    @Resource
    private SubagencyDAO subagencyDao;

    @Resource
    private AdviserDAO adviserDao;

    @Resource
    private RegionDAO regionDAO;

    @Resource
    private OfficialDAO officialDao;

    @Resource
    private ReceiveTypeDAO receiveTypeDao;

    @Resource
    private ServiceDAO serviceDao;

    @Resource
    private CommissionOrderCommentDAO commissionOrderCommentDao;

    @Resource
    private AdminUserDAO adminUserDao;

    @Resource
    private VisaDAO visaDao;

    @Resource
    private MailRemindDAO mailRemindDAO;

    @Resource
    private CommissionOrderTempDAO commissionOrderTempDao;

    @Resource
    private SchoolCourseDAO schoolCourseDAO;

    @Resource
    private SchoolInstitutionLocationDAO schoolInstitutionLocationDAO;

    @Resource
    private InvoiceDAO invoiceDAO;

    @Resource
    private ServiceOrderDAO serviceOrderDAO;

    @Override
    @Transactional(rollbackFor = ServiceException.class)
    public List<CommissionOrderDTO> addCommissionOrder(CommissionOrderDTO commissionOrderDto, Integer recommendAdviserId) throws ServiceException {
        if (commissionOrderDto == null) {
            ServiceException se = new ServiceException("commissionOrderDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (commissionOrderDto.getVerifyCode() != null) {
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(commissionOrderDto.getVerifyCode());
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao.listCommissionOrderByVerifyCode(commissionOrderDto.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(commissionOrderDto.getVerifyCode());
            if (commissionOrderDOS.size() > 0 || visaDOS.size() > 0) {
                ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (list.size() > 0) {
                for (CommissionOrderTempDO temp : list) {
                    if (temp.getServiceOrderId() != commissionOrderDto.getServiceOrderId()) {
                        ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                        se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                        throw se;
                    }
                }
            }
        }
        try {
            int serviceOrderId = commissionOrderDto.getServiceOrderId();
            if (commissionOrderDao.lockServiceOrder(serviceOrderId) == null)
                throw new ServiceException("服务订单不存在。");
            if (commissionOrderDao.findConflictingInstallment(mapper.map(commissionOrderDto, CommissionOrderDO.class)) != null)
                throw new ServiceException("已创建过佣金订单,不能重复创建!");

            double ratio = VisaPerformanceAllocation.primaryRatio(commissionOrderDto.getAdviserId(), recommendAdviserId);
            List<CommissionOrderDTO> records = new ArrayList<>(2);
            records.add(insertCommissionShare(commissionOrderDto, commissionOrderDto.getAdviserId(), ratio, false));
            if (ratio != 1.00)
                records.add(insertCommissionShare(commissionOrderDto, recommendAdviserId, ratio == 0.70 ? 0.30 : 0.70, true));

            CommissionOrderDTO primary = records.get(0);
            if (primary.isSettle() && primary.getInstallmentNum() == 1 && StringUtil.isNotEmpty(primary.getInvoiceNumber())) {
                invoiceDAO.insertCommissionOrderIdInInvoice(String.valueOf(primary.getId()), primary.getInvoiceNumber());
                invoiceDAO.updateScDescCommissionOrderByInvoiceNo(primary.getInvoiceNumber(), primary.getId());
            }
            return records;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public double getInstallmentReceipt(int id) {
        return commissionOrderDao.getInstallmentReceipt(id);
    }

    @Override
    public CommissionOrderDTO getOtherShare(CommissionOrderDTO order) {
        CommissionOrderDO other = commissionOrderDao.getOtherShare(mapper.map(order, CommissionOrderDO.class));
        return other == null ? null : mapper.map(other, CommissionOrderDTO.class);
    }

    @Override
    public void updateCourseForService(int serviceOrderId, Integer courseId, Integer locationId) {
        commissionOrderDao.updateCourseForService(serviceOrderId, courseId, locationId);
    }

    private static void addCounterpartAmount(Map<String, Object> changes, String field,
                                             double before, double after, double ratio) {
        if (Double.compare(before, after) != 0)
            changes.put(field, VisaPerformanceAllocation.counterpartAmount(after, ratio));
    }

    private CommissionOrderDTO insertCommissionShare(CommissionOrderDTO installment, int adviserId,
                                                      double ratio, boolean referral) throws ServiceException {
        CommissionOrderDTO record = new CommissionOrderDTO();
        BeanUtils.copyProperties(installment, record);
        record.setAdviserId(adviserId);
        record.setPerformanceRatio(ratio);
        record.setReferralShare(referral);
        if (ratio != 1.00) {
            record.setPerAmount(VisaPerformanceAllocation.share(installment.getPerAmount(), ratio));
            record.setAmount(VisaPerformanceAllocation.share(installment.getAmount(), ratio));
            record.setDiscount(VisaPerformanceAllocation.share(installment.getDiscount(), ratio));
            record.setCommission(VisaPerformanceAllocation.share(installment.getCommission(), ratio));
            record.setExpectAmount(VisaPerformanceAllocation.share(installment.getExpectAmount(), ratio));
            record.setSureExpectAmount(VisaPerformanceAllocation.share(installment.getSureExpectAmount(), ratio));
            record.setGst(VisaPerformanceAllocation.share(installment.getGst(), ratio));
            record.setDeductGst(VisaPerformanceAllocation.share(installment.getDeductGst(), ratio));
            record.setBonus(VisaPerformanceAllocation.share(installment.getBonus(), ratio));
        }
        if (referral) {
            record.setInvoiceNumber(null);
            record.setVerifyCode(null);
        }
        CommissionOrderDO row = mapper.map(record, CommissionOrderDO.class);
        if (commissionOrderDao.addCommissionOrder(row) != 1)
            throw new ServiceException("留学佣金分配保存失败。");
        record.setId(row.getId());
        return record;
    }

    @Override
    public int countCommissionOrder(Integer id, List<Integer> regionIdList, Integer maraId, Integer adviserId,
                                    Integer officialId, Integer userId, String name, String applicantName, String phone, String wechatUsername,
                                    Integer schoolId, Boolean isSettle, List<String> stateList, List<String> commissionStateList,
                                    String startKjApprovalDate, String endKjApprovalDate, String startDate, String endDate,
                                    String startInvoiceCreate, String endInvoiceCreate, Boolean isYzyAndYjy, String applyState)
            throws ServiceException {
        return commissionOrderDao.countCommissionOrder(id, regionIdList, maraId, adviserId, officialId, userId, name, applicantName,
                phone, wechatUsername, schoolId, isSettle, stateList, commissionStateList,
                theDateTo00_00_00(startKjApprovalDate), theDateTo23_59_59(endKjApprovalDate), startDate, endDate,
                startInvoiceCreate, theDateTo23_59_59(endInvoiceCreate), isYzyAndYjy, applyState);
    }

    @Override
    public List<CommissionOrderListDTO> listCommissionOrder(Integer id, List<Integer> regionIdList, Integer maraId,
                                                            Integer adviserId, Integer officialId, Integer userId, String name, String applicantName, String phone,
                                                            String wechatUsername, Integer schoolId, Boolean isSettle, List<String> stateList,
                                                            List<String> commissionStateList, String startKjApprovalDate, String endKjApprovalDate, String startDate,
                                                            String endDate, String startInvoiceCreate, String endInvoiceCreate, Boolean isYzyAndYjy, String applyState,
                                                            int pageNum, int pageSize, Sorter sorter) throws ServiceException, InterruptedException {
        if (pageNum < 0) {
            pageNum = DEFAULT_PAGE_NUM;
        }
        if (pageSize < 0) {
            pageSize = DEFAULT_PAGE_SIZE;
        }
        String orderBy = "ORDER BY co.gmt_create DESC, co.installment_num ASC";
        if (sorter != null) {
            if (sorter.getId() != null)
                orderBy = StringUtil.merge("ORDER BY ", sorter.getOrderBy("co.id", sorter.getId()));
            if (sorter.getUserName() != null)
                orderBy = StringUtil.merge("ORDER BY ", sorter.getOrderBy("u.name", sorter.getUserName()));
            if (sorter.getAdviserName() != null)
                orderBy = StringUtil.merge("ORDER BY ", sorter.getOrderBy("a.name", sorter.getAdviserName()));
        }
        List<CommissionOrderListDTO> commissionOrderListDtoList = Collections.synchronizedList(new ArrayList<>());
        List<CommissionOrderListDO> commissionOrderListDoList = new ArrayList<>();
        try {
            commissionOrderListDoList = commissionOrderDao.listCommissionOrder(id, regionIdList, maraId, adviserId,
					officialId, userId, name, applicantName, phone, wechatUsername, schoolId, isSettle, stateList,
					commissionStateList, theDateTo00_00_00(startKjApprovalDate), theDateTo23_59_59(endKjApprovalDate),
					theDateTo00_00_00(startDate), theDateTo23_59_59(endDate), startInvoiceCreate,
					theDateTo23_59_59(endInvoiceCreate), isYzyAndYjy, applyState, pageNum * pageSize, pageSize,
					orderBy);
            if (commissionOrderListDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        CountDownLatch latch = new CountDownLatch(commissionOrderListDoList.size());
        for (CommissionOrderListDO commissionOrderListDo : commissionOrderListDoList) {
            ThreadPoolExecutor executor = GlobalThreadPool.getInstance();
            executor.submit(() -> {
                try {
                    commissionOrderListDtoList.add(buildCommissionOrderListDto(commissionOrderListDo));
                    latch.countDown(); // 完成任务，计数器减一
                } catch (Exception e) {
                    latch.countDown();
                    e.printStackTrace();
                }
            });
        }
        latch.await();
        return commissionOrderListDtoList.stream().sorted(Comparator.comparing(CommissionOrderListDTO::getId).reversed()).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = ServiceException.class)
    public int updateCommissionOrder(CommissionOrderDTO commissionOrderDto) throws ServiceException {
        if (commissionOrderDto == null) {
            ServiceException se = new ServiceException("commissionOrderDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (commissionOrderDto.getVerifyCode() != null) {
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(commissionOrderDto.getVerifyCode());
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao.listCommissionOrderByVerifyCode(commissionOrderDto.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(commissionOrderDto.getVerifyCode());
            if (visaDOS.size() > 0) {
                ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (commissionOrderDOS.size() > 0) {
                for (CommissionOrderDO commissionOrderDO : commissionOrderDOS) {
                    // 同一服务订单的各期佣金允许共用对账code。
                    boolean sameServiceOrder = commissionOrderDto.getServiceOrderId() > 0
                            && commissionOrderDO.getServiceOrderId() == commissionOrderDto.getServiceOrderId();
                    if (commissionOrderDO.getId() != commissionOrderDto.getId() && !sameServiceOrder) {
                        ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                        se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                        throw se;
                    }
                }
            }
            if (list.size() > 0) {
                for (CommissionOrderTempDO temp : list) {
                    if (temp.getServiceOrderId() != commissionOrderDto.getServiceOrderId()) {
                        ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                        se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                        throw se;
                    }
                }
            }
        }
        try {
            CommissionOrderDO commissionOrderDo = mapper.map(commissionOrderDto, CommissionOrderDO.class);
            if (commissionOrderDto.getPerformanceRatio() < 1) {
                commissionOrderDao.lockServiceOrder(commissionOrderDto.getServiceOrderId());
                CommissionOrderDO before = commissionOrderDao.getCommissionOrderById(commissionOrderDto.getId());
                if (before == null)
                    throw new ServiceException("佣金订单不存在。");
                Map<String, Object> changes = new HashMap<>();
                addCounterpartAmount(changes, "perAmount", before.getPerAmount(), commissionOrderDo.getPerAmount(), before.getPerformanceRatio());
                addCounterpartAmount(changes, "amount", before.getAmount(), commissionOrderDo.getAmount(), before.getPerformanceRatio());
                addCounterpartAmount(changes, "discount", before.getDiscount(), commissionOrderDo.getDiscount(), before.getPerformanceRatio());
                addCounterpartAmount(changes, "sureExpectAmount", before.getSureExpectAmount(), commissionOrderDo.getSureExpectAmount(), before.getPerformanceRatio());
                addCounterpartAmount(changes, "schoolPaymentAmount", before.getSchoolPaymentAmount(), commissionOrderDo.getSchoolPaymentAmount(), before.getPerformanceRatio());
                addCounterpartAmount(changes, "bonus", before.getBonus(), commissionOrderDo.getBonus(), before.getPerformanceRatio());
                if (!changes.isEmpty()) {
                    CommissionOrderDO other = commissionOrderDao.getOtherShare(before);
                    if (other == null)
                        throw new ServiceException("同一期留学佣金缺少顾问分成记录。");
                    changes.put("id", other.getId());
                    if (commissionOrderDao.updateCounterpartAmounts(changes) != 1)
                        throw new ServiceException("留学佣金分成更新失败。");
                }
            }
            LOG.info("修改留学佣金订单(commissionOrderDo=" + commissionOrderDo + ").");
            return commissionOrderDao.updateCommissionOrder(commissionOrderDo);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public List<CommissionOrderListDTO> listThisMonthCommissionOrder(Integer adviserId, Integer officialId)
            throws ServiceException {
        List<CommissionOrderListDTO> commissionOrderListDtoList = new ArrayList<>();
        List<CommissionOrderListDO> commissionOrderListDoList = new ArrayList<>();
        try {
            commissionOrderListDoList = commissionOrderDao.listThisMonthCommissionOrderAtDashboard(adviserId,
                    officialId);
            if (commissionOrderListDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        commissionOrderListDoList.forEach(commissionOrderListDo -> commissionOrderListDtoList
                .add(buildCommissionOrderListDto(commissionOrderListDo)));
        return commissionOrderListDtoList;
    }

    @Override
    public List<CommissionOrderListDTO> listHalfAYearCommissionOrder(Integer adviserId, Integer officialId)
            throws ServiceException {
        List<CommissionOrderListDTO> commissionOrderListDtoList = new ArrayList<>();
        List<CommissionOrderListDO> commissionOrderListDoList = new ArrayList<>();
        try {
            // 获取当前日期
            LocalDate currentDate = LocalDate.now();
            // 格式化当前日期为YYYYMM
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMM");
            String currentDateFormatted = currentDate.format(formatter);
            // 计算半年前的日期
            LocalDate sixMonthsAgo = currentDate.minusMonths(5);
            // 格式化半年前的日期为YYYYMM
            String sixMonthsAgoFormatted = sixMonthsAgo.format(formatter);
            commissionOrderListDoList = commissionOrderDao.listHalfAYearCommissionOrder(adviserId,
                    officialId, currentDateFormatted, sixMonthsAgoFormatted);
            if (commissionOrderListDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        commissionOrderListDoList.forEach(commissionOrderListDo -> commissionOrderListDtoList
                .add(buildCommissionOrderListDto(commissionOrderListDo)));
        return commissionOrderListDtoList;
    }

    @Override
    public CommissionOrderListDTO getCommissionOrderById(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        CommissionOrderListDTO commissionOrderListDto = null;
        try {
            CommissionOrderListDO commissionOrderListDo = commissionOrderDao.getCommissionOrderById(id);
            if (commissionOrderListDo == null)
                return null;
            commissionOrderListDto = buildCommissionOrderListDto(commissionOrderListDo);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
        return commissionOrderListDto;
    }

    @Override
    public List<CommissionInfoDTO> getCommissionInfoById(int id, int adviserId) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        List<CommissionInfoDTO> commissionInfoDTOS = null;
        try {
            List<CommissionInfoDO> commissionInfoDOList = commissionOrderDao.getCommissionInfoById(id, adviserId);
            if (commissionInfoDOList == null) {
                ServiceException se = new ServiceException("没有找到相应的佣金记录");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (!commissionInfoDOList.isEmpty() && commissionInfoDOList.size() != commissionInfoDOList.get(0).getInstallment()) {
                commissionInfoDOList = commissionOrderDao.getCommissionInfoById(id, 0);
            }
            commissionInfoDTOS = buildCommissionInfoDto(commissionInfoDOList);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
        return commissionInfoDTOS;

    }

    private List<CommissionInfoDTO> buildCommissionInfoDto(List<CommissionInfoDO> commissionInfoDO) {
        List<CommissionInfoDTO> commissionInfoDTOList = new ArrayList<>();
        CommissionInfoDTO commissionInfoDTO = new CommissionInfoDTO();
        for (int i = 0; i < commissionInfoDO.size(); i++) {
            commissionInfoDTO = new CommissionInfoDTO();
            DecimalFormat df = new DecimalFormat("0.00");
            commissionInfoDTO.setServiceOrderId(commissionInfoDO.get(i).getServiceOrderId());
            commissionInfoDTO.setCommissionorderid(commissionInfoDO.get(i).getId());
            commissionInfoDTO.setState(commissionInfoDO.get(i).getState());
            commissionInfoDTO.setInstallment(commissionInfoDO.get(i).getInstallment());
            commissionInfoDTO.setInstallmentNum(commissionInfoDO.get(i).getInstallmentNum());
            commissionInfoDTO.setState(commissionInfoDO.get(i).getState());
            commissionInfoDTO.setStartDate(commissionInfoDO.get(i).getStartDate());
            commissionInfoDTO.setEndDate(commissionInfoDO.get(i).getEndDate());
            commissionInfoDTO.setTuitionFee(df.format(commissionInfoDO.get(i).getTuitionFee()));
            commissionInfoDTO.setPerTermTuitionFee(df.format(commissionInfoDO.get(i).getPerTermTuitionFee()));
            commissionInfoDTO.setInstallmentDueDate(commissionInfoDO.get(i).getInstallmentDueDate());
            commissionInfoDTO.setStudentCode(commissionInfoDO.get(i).getStudentCode());
            commissionInfoDTOList.add(commissionInfoDTO);
        }

        return commissionInfoDTOList;
    }

    @Override
    public List<CommissionOrderListDTO> listCommissionOrderByInvoiceNumber(String invoiceNumber)
            throws ServiceException {
        if (StringUtil.isEmpty(invoiceNumber)) {
            ServiceException se = new ServiceException("invoiceNumber error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        List<CommissionOrderListDTO> commissionOrderListDtoList = new ArrayList<>();
        try {
            List<CommissionOrderListDO> commissionOrderListDoList = commissionOrderDao
                    .listCommissionOrderByInvoiceNumber(invoiceNumber);
            if (commissionOrderListDoList == null)
                return null;
            commissionOrderListDoList.forEach(commissionOrderListDo -> commissionOrderListDtoList
                    .add(buildCommissionOrderListDto(commissionOrderListDo)));
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
        return commissionOrderListDtoList;
    }

    @Override
    public List<CommissionOrderReportDTO> listCommissionOrderReport(String startDate, String endDate, String dateType,
                                                                    String dateMethod, Integer regionId, Integer adviserId, List<String> adviserIdList) throws ServiceException {
        List<CommissionOrderReportDO> commissionOrderReportDoList = new ArrayList<>();
        List<CommissionOrderReportDTO> commissionOrderReportDtoList = new ArrayList<>();
        try {
            commissionOrderReportDoList = commissionOrderDao.listCommissionOrderReport(startDate,
                    theDateTo23_59_59(endDate), dateType, dateMethod, regionId, adviserId, adviserIdList);
            if (commissionOrderReportDoList == null)
                return null;
            commissionOrderReportDoList.forEach(commissionOrderReportDo -> commissionOrderReportDtoList
                    .add(mapper.map(commissionOrderReportDo, CommissionOrderReportDTO.class)));
            return commissionOrderReportDtoList;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
    }

    @Override
    public CommissionOrderListDTO getFirstCommissionOrderByServiceOrderId(int serviceOrderId) throws ServiceException {
        if (serviceOrderId <= 0) {
            ServiceException se = new ServiceException("serviceOrderId error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        CommissionOrderListDTO commissionOrderListDto = null;
        try {
            CommissionOrderListDO commissionOrderListDo = commissionOrderDao
                    .getFirstCommissionOrderByServiceOrderId(serviceOrderId);
            if (commissionOrderListDo == null)
                return null;
            commissionOrderListDto = buildCommissionOrderListDto(commissionOrderListDo);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
        return commissionOrderListDto;
    }

    private CommissionOrderListDTO buildCommissionOrderListDto(CommissionOrderListDO commissionOrderListDo) {
        CommissionOrderListDTO commissionOrderListDto = mapper.map(commissionOrderListDo, CommissionOrderListDTO.class);
        if (commissionOrderListDo.getUserId() > 0) {
            UserDO userDo = userDao.getUserById(commissionOrderListDo.getUserId());
            if (userDo != null) {
                commissionOrderListDto.setUser(mapper.map(userDo, UserDTO.class));
                commissionOrderListDto.setBirthday(userDo.getBirthday());
            }
            if (commissionOrderListDo.getApplicantId() > 0) {

                ApplicantDTO applicantDto = mapper.map(applicantDao.getById(commissionOrderListDo.getApplicantId()),
                        ApplicantDTO.class);

                List<ServiceOrderApplicantDO> serviceOrderApplicantDoList = serviceOrderApplicantDao
                        .list(commissionOrderListDo.getServiceOrderId(), commissionOrderListDo.getApplicantId());
                if (serviceOrderApplicantDoList != null && serviceOrderApplicantDoList.size() > 0
                        && serviceOrderApplicantDoList.get(0) != null) {
                    applicantDto.setUrl(serviceOrderApplicantDoList.get(0).getUrl());
                    applicantDto.setContent(serviceOrderApplicantDoList.get(0).getContent());
                }

                commissionOrderListDto.setApplicant(applicantDto);
                commissionOrderListDto.setApplicantId(commissionOrderListDo.getApplicantId());
            }
        }
        if (commissionOrderListDo.getSchoolId() > 0) { // 旧学校库，已废弃
            SchoolDO schoolDo = schoolDao.getSchoolById(commissionOrderListDo.getSchoolId());
            if (schoolDo != null)
                commissionOrderListDto.setSchool(mapper.map(schoolDo, SchoolDTO.class));
        }
        if (commissionOrderListDo.getSubagencyId() > 0) {
            SubagencyDO subagencyDo = subagencyDao.getSubagencyById(commissionOrderListDo.getSubagencyId());
            if (subagencyDo != null)
                commissionOrderListDto.setSubagency(mapper.map(subagencyDo, SubagencyDTO.class));
        }
        if (commissionOrderListDo.getAdviserId() > 0) {
            AdviserDO adviserDo = adviserDao.getAdviserById(commissionOrderListDo.getAdviserId());
            if (adviserDo != null)
                commissionOrderListDto.setAdviser(mapper.map(adviserDo, AdviserDTO.class));
        }
        if (commissionOrderListDo.getOfficialId() > 0) {
            OfficialDO officialDo = officialDao.getOfficialById(commissionOrderListDo.getOfficialId());
            if (officialDo != null)
                commissionOrderListDto.setOfficial(mapper.map(officialDo, OfficialDTO.class));
        }
        if (commissionOrderListDo.getReceiveTypeId() > 0) {
            ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(commissionOrderListDo.getReceiveTypeId());
            if (receiveTypeDo != null)
                commissionOrderListDto.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));
        }
        if (commissionOrderListDo.getServiceId() > 0) {
            ServiceDO serviceDo = serviceDao.getServiceById(commissionOrderListDo.getServiceId());
            if (serviceDo != null)
                commissionOrderListDto.setService(mapper.map(serviceDo, ServiceDTO.class));
        }
        List<CommissionOrderDO> list = commissionOrderDao.listCommissionOrderByCode(commissionOrderListDo.getCode());
        if (list != null) {
            double totalPerAmount = 0.00;
            double totalAmount = 0.00;
            for (CommissionOrderDO commissionOrderDo : list) {
                if (commissionOrderListDo.getPerformanceRatio() < 1
                        && commissionOrderDo.getInstallmentNum() == commissionOrderListDo.getInstallmentNum()
                        && commissionOrderDo.getServiceOrderId() == commissionOrderListDo.getServiceOrderId()
                        && commissionOrderDo.isReferralShare() != commissionOrderListDo.isReferralShare()) {
                    commissionOrderListDto.setInvoiceOrderId(commissionOrderListDo.isReferralShare()
                            ? commissionOrderDo.getId() : commissionOrderListDo.getId());
                    commissionOrderListDto.setInvoiceReceiptAmount(roundHalfUp2(commissionOrderDo.getAmount() + commissionOrderListDo.getAmount()));
                    commissionOrderListDto.setInvoiceExpectAmount(roundHalfUp2(commissionOrderDo.getExpectAmount() + commissionOrderListDo.getExpectAmount()));
                }
                totalPerAmount += commissionOrderDo.getPerAmount();
                // if (commissionOrderDo.getBonus() > 0)
                if (commissionOrderDo.getPaymentVoucherImageUrl1() != null
                        || commissionOrderDo.getPaymentVoucherImageUrl2() != null)
                    totalAmount += commissionOrderDo.getAmount(); // TODO: sulei
            }
            commissionOrderListDto.setTotalPerAmount(totalPerAmount);
            commissionOrderListDto.setTotalAmount(totalAmount);
        }

        // List<MailRemindDO> mailRemindDOS =
        // mailRemindDAO.list(null,null,null,null,null,commissionOrderListDo.getId(),null,false,true);
        // if (mailRemindDOS.size() > 0){
        // List<MailRemindDTO> mailRemindDTOS = new ArrayList<>();
        // mailRemindDOS.forEach(mailRemindDO ->{
        // mailRemindDTOS.add(mapper.map(mailRemindDO,MailRemindDTO.class));
        // });
        // commissionOrderListDto.setMailRemindDTOS(mailRemindDTOS);
        // }

        // 添加服务订单信息
        ServiceOrderDO serviceOrderById = serviceOrderDAO.getServiceOrderById(commissionOrderListDto.getServiceOrderId());
        if (ObjectUtil.isNotNull(serviceOrderById)) {
            if (StringUtil.isEmpty(serviceOrderById.getAdviserName()) && serviceOrderById.getAdviserId() > 0) {
                AdviserDO primaryAdviser = adviserDao.getAdviserById(serviceOrderById.getAdviserId());
                if (primaryAdviser != null)
                    serviceOrderById.setAdviserName(primaryAdviser.getName());
            }
            Integer recommendAdviserId = serviceOrderById.getRecommendAdviserId();
            if (recommendAdviserId != null && recommendAdviserId > 0) {
                AdviserDO recommendAdviser = adviserDao.getAdviserById(recommendAdviserId);
                if (recommendAdviser != null) {
                    AdviserDTO recommendAdviserDto = mapper.map(recommendAdviser, AdviserDTO.class);
                    RegionDO region = regionDAO.getRegionById(recommendAdviser.getRegionId());
                    if (region != null) {
                        recommendAdviserDto.setRegionName(region.getName());
                        recommendAdviserDto.setRegionDo(region);
                    }
                    serviceOrderById.setRecommendAdviser(recommendAdviserDto);
                }
            }
            commissionOrderListDto.setServiceOrder(serviceOrderById);
        }

        // 添加新学校相关
        if (commissionOrderListDo.getCourseId() > 0) {
            SchoolInstitutionListDTO schoolInstitutionInfo = schoolCourseDAO
                    .getSchoolInstitutionInfoByCourseId(commissionOrderListDo.getCourseId());
            if (commissionOrderListDo.getSchoolInstitutionLocationId() > 0 && schoolInstitutionInfo != null) {
                SchoolInstitutionLocationDO schoolInstitutionLocationDO = schoolInstitutionLocationDAO
                        .getById(commissionOrderListDo.getSchoolInstitutionLocationId());
                schoolInstitutionInfo.setSchoolInstitutionLocationDO(schoolInstitutionLocationDO);
            }
            commissionOrderListDto.setSchoolInstitutionListDTO(schoolInstitutionInfo);
        }

        // 是否退款
        RefundDO refundDo = refundDao.getRefundByCommissionOrderId(commissionOrderListDo.getId());
        commissionOrderListDto.setRefunded(refundDo != null && StringUtil.equals("PAID", refundDo.getState()));

        // 汇率币种计算金额
        Double exchangeRate = commissionOrderListDo.getExchangeRate();
        if ("AUD".equalsIgnoreCase(commissionOrderListDo.getCurrency())) {
            commissionOrderListDto.setAmountAUD(commissionOrderListDto.getAmount());
            commissionOrderListDto.setAmountCNY(roundHalfUp2(commissionOrderListDto.getAmount() * exchangeRate));
			commissionOrderListDto.setPerAmountAUD(commissionOrderListDto.getPerAmount());
			commissionOrderListDto.setPerAmountCNY(roundHalfUp2(commissionOrderListDto.getPerAmount() * exchangeRate));
			commissionOrderListDto.setTotalAmountAUD(commissionOrderListDto.getTotalAmount());
			commissionOrderListDto
					.setTotalAmountCNY(roundHalfUp2(commissionOrderListDto.getTotalAmount() * exchangeRate));
			commissionOrderListDto.setTotalPerAmountAUD(commissionOrderListDto.getTotalPerAmount());
            commissionOrderListDto
                    .setTotalPerAmountCNY(roundHalfUp2(commissionOrderListDto.getTotalPerAmount() * exchangeRate));
            commissionOrderListDto.setExpectAmountAUD(commissionOrderListDto.getExpectAmount());
            commissionOrderListDto
                    .setExpectAmountCNY(roundHalfUp2(commissionOrderListDto.getExpectAmount() * exchangeRate));
            commissionOrderListDto.setSureExpectAmountAUD(commissionOrderListDto.getSureExpectAmount());
            commissionOrderListDto
                    .setSureExpectAmountCNY(roundHalfUp2(commissionOrderListDto.getSureExpectAmount() * exchangeRate));
            commissionOrderListDto.setDiscountAUD(commissionOrderListDto.getDiscount());
            commissionOrderListDto.setGstAUD(commissionOrderListDto.getGst());
            commissionOrderListDto.setDeductGstAUD(commissionOrderListDto.getDeductGst());
            commissionOrderListDto.setBonusAUD(commissionOrderListDto.getBonus());
        }
        if ("CNY".equalsIgnoreCase(commissionOrderListDo.getCurrency())) {
            commissionOrderListDto.setAmountAUD(roundHalfUp2(commissionOrderListDto.getAmount() / exchangeRate));
            commissionOrderListDto.setAmountCNY(commissionOrderListDto.getAmount());
            commissionOrderListDto.setPerAmountAUD(roundHalfUp2(commissionOrderListDto.getPerAmount() / exchangeRate));
			commissionOrderListDto.setPerAmountCNY(commissionOrderListDto.getPerAmount());
			commissionOrderListDto
					.setTotalAmountAUD(roundHalfUp2(commissionOrderListDto.getTotalAmount() / exchangeRate));
			commissionOrderListDto.setTotalAmountCNY(commissionOrderListDto.getTotalAmount());
			commissionOrderListDto
                    .setTotalPerAmountAUD(roundHalfUp2(commissionOrderListDto.getTotalPerAmount() / exchangeRate));
            commissionOrderListDto.setTotalPerAmountCNY(commissionOrderListDto.getTotalPerAmount());
//            commissionOrderListDto
//                    .setExpectAmountAUD(roundHalfUp2(commissionOrderListDto.getExpectAmount() / exchangeRate));
//            commissionOrderListDto.setExpectAmountCNY(commissionOrderListDto.getExpectAmount());
//			commissionOrderListDto
//					.setSureExpectAmountAUD(roundHalfUp2(commissionOrderListDto.getSureExpectAmount() / exchangeRate));
//			commissionOrderListDto.setSureExpectAmountCNY(commissionOrderListDto.getSureExpectAmount());
//            commissionOrderListDto
//			.setSureExpectAmountAUD(roundHalfUp2(commissionOrderListDto.getSureExpectAmount() / exchangeRate));
//	commissionOrderListDto.setSureExpectAmountCNY(commissionOrderListDto.getSureExpectAmount());
            // 人民币的预收业绩等于本次收款金额澳币 2023-1-27
			commissionOrderListDto.setExpectAmountAUD(commissionOrderListDto.getAmountAUD());
			commissionOrderListDto.setExpectAmountCNY(commissionOrderListDto.getAmount());
			// 留学确认预收业绩等于学校支付澳币金额? 2023-1-27
			commissionOrderListDto
					.setSureExpectAmountAUD(roundHalfUp2(commissionOrderListDto.getSureExpectAmount() / exchangeRate));
			commissionOrderListDto.setSureExpectAmountCNY(commissionOrderListDto.getSureExpectAmount());
			
            commissionOrderListDto.setDiscountAUD(roundHalfUp2(commissionOrderListDto.getDiscount() / exchangeRate));
            commissionOrderListDto.setGstAUD(roundHalfUp2(commissionOrderListDto.getGst() / exchangeRate));
            commissionOrderListDto.setDeductGstAUD(roundHalfUp2(commissionOrderListDto.getDeductGst() / exchangeRate));
            commissionOrderListDto.setBonusAUD(roundHalfUp2(commissionOrderListDto.getBonus() / exchangeRate));
        }

        return commissionOrderListDto;
    }

    @Override
    public int addComment(CommissionOrderCommentDTO commissionOrderCommentDto) throws ServiceException {
        if (commissionOrderCommentDto == null) {
            ServiceException se = new ServiceException("commissionOrderCommentDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            CommissionOrderCommentDO commissionOrderCommentDo = mapper.map(commissionOrderCommentDto,
                    CommissionOrderCommentDO.class);
            if (commissionOrderCommentDao.add(commissionOrderCommentDo) > 0) {
                commissionOrderCommentDto.setId(commissionOrderCommentDo.getId());
                return commissionOrderCommentDo.getId();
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
    public List<CommissionOrderCommentDTO> listComment(int id) throws ServiceException {
        List<CommissionOrderCommentDTO> commissionOrderCommentDtoList = new ArrayList<>();
        List<CommissionOrderCommentDO> commissionOrderCommentDoList = new ArrayList<>();
        try {
            commissionOrderCommentDoList = commissionOrderCommentDao.list(id);
            if (commissionOrderCommentDoList == null)
                return null;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
        for (CommissionOrderCommentDO commissionOrderCommentDo : commissionOrderCommentDoList) {
            CommissionOrderCommentDTO commissionOrderCommentDto = mapper.map(commissionOrderCommentDo,
                    CommissionOrderCommentDTO.class);
            AdminUserDO adminUserDo = adminUserDao.getAdminUserById(commissionOrderCommentDo.getAdminUserId());
            if (adminUserDo != null)
                commissionOrderCommentDto.setAdminUserName(adminUserDo.getUsername());
            commissionOrderCommentDtoList.add(commissionOrderCommentDto);
        }
        return commissionOrderCommentDtoList;
    }

    @Override
    public int deleteComment(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return commissionOrderCommentDao.delete(id);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    @Transactional(rollbackFor = ServiceException.class)
	public int deleteCommissionOrder(int id) throws ServiceException {
		if (id <= 0) {
			ServiceException se = new ServiceException("id error !");
			se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
			throw se;
		}
		try {
			CommissionOrderListDO currentCommissionOrderListDo = commissionOrderDao.getCommissionOrderById(id);
			if (currentCommissionOrderListDo == null)
                return 0;
            commissionOrderDao.lockServiceOrder(currentCommissionOrderListDo.getServiceOrderId());
            if (currentCommissionOrderListDo.getPerformanceRatio() < 1) {
                CommissionOrderDO other = commissionOrderDao.getOtherShare(currentCommissionOrderListDo);
                if (other == null || commissionOrderDao.deleteCommissionOrderById(other.getId()) <= 0)
                    throw new ServiceException("同一期佣金分成删除失败。");
            }
			List<CommissionOrderDO> commissionOrderList = commissionOrderDao
					.listCommissionOrderByServiceOrderId(currentCommissionOrderListDo.getServiceOrderId());
			for (CommissionOrderDO commissionOrderDo : commissionOrderList) {
				commissionOrderDo.setInstallment(commissionOrderDo.getInstallment() - 1);
				if (commissionOrderDo.getInstallmentNum() > currentCommissionOrderListDo.getInstallmentNum())
					commissionOrderDo.setInstallmentNum(commissionOrderDo.getInstallmentNum() - 1);
				commissionOrderDao.updateCommissionOrder(commissionOrderDo);
			}
			return commissionOrderDao.deleteCommissionOrderById(id);
		} catch (Exception e) {
			ServiceException se = new ServiceException(e);
			se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
			throw se;
		}
	}

    @Override
    public void sendRefuseEmail(int id) {
        CommissionOrderDO commissionOrderDo = commissionOrderDao.getCommissionOrderById(id);
        AdviserDO adviserDo = adviserDao.getAdviserById(commissionOrderDo.getAdviserId());
//		OfficialDO officialDo = officialDao.getOfficialById(commissionOrderDo.getOfficialId());
        // 发送给顾问
        sendMail(adviserDo.getEmail(), "留学佣金订单驳回提醒", StringUtil.merge("亲爱的:", adviserDo.getName(), "<br/>",
                "您的订单已被驳回。<br>订单号:", commissionOrderDo.getId(), "<br/>驳回原因:", commissionOrderDo.getRefuseReason()));
        // 发送给文案
//		SendEmailUtil.send(officialDo.getEmail(), "留学佣金订单驳回提醒", StringUtil.merge("亲爱的:", officialDo.getName(), "<br/>",
//				"您的订单已被驳回。<br>订单号:", commissionOrderDo.getId(), "<br/>驳回原因:", commissionOrderDo.getRefuseReason()));
    }

    @Override
    public int updateCommissionOrderByServiceOrderId(CommissionOrderDTO commissionOrderDto) throws ServiceException {
        if (commissionOrderDto == null) {
            ServiceException se = new ServiceException("commissionOrderDto is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (commissionOrderDto.getVerifyCode() != null) {
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(commissionOrderDto.getVerifyCode());
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao.listCommissionOrderByVerifyCode(commissionOrderDto.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(commissionOrderDto.getVerifyCode());
            if (visaDOS.size() > 0) {
                ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (commissionOrderDOS.size() > 0) {
                for (CommissionOrderDO commissionOrderDO : commissionOrderDOS) {
                    if (commissionOrderDO.getId() != commissionOrderDto.getId()) {
                        ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                        se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                        throw se;
                    }
                }
            }
            if (list.size() > 0) {
                for (CommissionOrderTempDO temp : list) {
                    if (temp.getServiceOrderId() != commissionOrderDto.getServiceOrderId()) {
                        ServiceException se = new ServiceException("对账code:" + commissionOrderDto.getVerifyCode() + "已经存在,请重新创建新的code!");
                        se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                        throw se;
                    }
                }
            }
        }
        try {
            CommissionOrderDO commissionOrderDo = mapper.map(commissionOrderDto, CommissionOrderDO.class);
			/*
			// 同步修改同一批佣金订单的顾问和文案
			if (commissionOrderDo.getAdviserId() > 0 || commissionOrderDo.getOfficialId() > 0) {
				CommissionOrderListDO commissionOrderListDo = commissionOrderDao.getCommissionOrderById(commissionOrderDo.getId());
				if (commissionOrderListDo == null) {
					ServiceException se = new ServiceException("佣金订单ID:" + commissionOrderDo.getId() + ",数据不正确或不存在!");
					se.setCode(ErrorCodeEnum.DATA_ERROR.code());
					throw se;
				}
				for (CommissionOrderDO _commissionOrderDo : commissionOrderDao
						.listCommissionOrderByCode(commissionOrderListDo.getCode())) {
					if (_commissionOrderDo.getId() != commissionOrderDo.getId() && (ReviewKjStateEnum.PENDING.toString()
							.equalsIgnoreCase(_commissionOrderDo.getState())
							|| ReviewKjStateEnum.REVIEW.toString().equalsIgnoreCase(_commissionOrderDo.getState())
							|| ReviewKjStateEnum.WAIT.toString().equalsIgnoreCase(_commissionOrderDo.getState()))) {
						_commissionOrderDo.setAdviserId(commissionOrderDo.getAdviserId());
						_commissionOrderDo.setOfficialId(commissionOrderDo.getOfficialId());
						commissionOrderDao.updateCommissionOrder(_commissionOrderDo);
					}
				}
			}
			 */
            if (commissionOrderDao.updateCommissionOrderByServiceOrderId(commissionOrderDo) <= 0)
                return 0;
            CommissionInfoDO installment = commissionOrderDao.getCommissionStateById(
                    commissionOrderDo.getServiceOrderId(), commissionOrderDo.getInstallmentNum());
            return installment == null ? 0 : installment.getId();
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    // temp

    @Override
    public int addCommissionOrderTemp(CommissionOrderTempDTO commissionOrderTempDTO) throws ServiceException {
        if (commissionOrderTempDTO == null) {
            ServiceException se = new ServiceException("commissionOrderTempDTO is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (StringUtil.isNotBlank(commissionOrderTempDTO.getVerifyCode())) {
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(commissionOrderTempDTO.getVerifyCode());
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao.listCommissionOrderByVerifyCode(commissionOrderTempDTO.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(commissionOrderTempDTO.getVerifyCode());
            if (commissionOrderDOS.size() > 0 || visaDOS.size() > 0 || list.size() > 0) {
                ServiceException se = new ServiceException("对账code:" + commissionOrderTempDTO.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
        }
        try {
            CommissionOrderTempDO commissionOrderTempDO = mapper.map(commissionOrderTempDTO, CommissionOrderTempDO.class);
            int i = commissionOrderTempDao.addCommissionOrderTemp(commissionOrderTempDO);
            if (i > 0) {
                commissionOrderTempDTO.setId(commissionOrderTempDO.getId());
                return commissionOrderTempDTO.getId();
            }
            return 0;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public CommissionOrderTempDTO getCommissionOrderTempByServiceOrderId(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            CommissionOrderTempDO commissionOrderTempDO = commissionOrderTempDao.getCommissionOrderTempByServiceOrderId(id);
            if (commissionOrderTempDO == null)
                return null;
            CommissionOrderTempDTO commissionOrderTempDTO = mapper.map(commissionOrderTempDO, CommissionOrderTempDTO.class);

            ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(commissionOrderTempDO.getReceiveTypeId());
            if (receiveTypeDo != null)
                commissionOrderTempDTO.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));

            return putCurrencyDataByCommissionOrderTempDTO(commissionOrderTempDTO);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int updateCommissionOrderTemp(CommissionOrderTempDTO tempDTO) throws ServiceException {
        if (tempDTO == null) {
            ServiceException se = new ServiceException("CommissionOrderTempDTO is null !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        if (StringUtil.isNotBlank(tempDTO.getVerifyCode())) {
            List<CommissionOrderTempDO> list = commissionOrderTempDao.getCommissionOrderTempByVerifyCode(tempDTO.getVerifyCode());
            List<CommissionOrderDO> commissionOrderDOS = commissionOrderDao.listCommissionOrderByVerifyCode(tempDTO.getVerifyCode());
            List<VisaDO> visaDOS = visaDao.listVisaByVerifyCode(tempDTO.getVerifyCode());
            if (commissionOrderDOS.size() > 0 || visaDOS.size() > 0) {
                ServiceException se = new ServiceException("对账code:" + tempDTO.getVerifyCode() + "已经存在,请重新创建新的code!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (list.size() > 0)
                if (list.get(0).getId() != tempDTO.getId()) {//理论上如果存在的话，只会有一个
                    ServiceException se = new ServiceException("对账code:" + tempDTO.getVerifyCode() + "已经存在,请重新创建新的code!");
                    se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                    throw se;
                }

        }
        try {

            CommissionOrderTempDO commissionOrderTempDO = mapper.map(tempDTO, CommissionOrderTempDO.class);
            return commissionOrderTempDao.update(commissionOrderTempDO);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public CommissionOrderTempDTO getCommissionOrderTempById(int id) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            CommissionOrderTempDO commissionOrderTempDO = commissionOrderTempDao.getCommissionOrderTempById(id);
            if (commissionOrderTempDO == null)
                return null;
            CommissionOrderTempDTO commissionOrderTempDTO = mapper.map(commissionOrderTempDO, CommissionOrderTempDTO.class);

            ReceiveTypeDO receiveTypeDo = receiveTypeDao.getReceiveTypeById(commissionOrderTempDO.getReceiveTypeId());
            if (receiveTypeDo != null)
                commissionOrderTempDTO.setReceiveType(mapper.map(receiveTypeDo, ReceiveTypeDTO.class));

            return putCurrencyDataByCommissionOrderTempDTO(commissionOrderTempDTO);
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }


    private CommissionOrderTempDTO putCurrencyDataByCommissionOrderTempDTO(
            CommissionOrderTempDTO commissionOrderTempDto) {
        // 汇率币种计算金额
        Double exchangeRate = commissionOrderTempDto.getExchangeRate();
        if ("AUD".equalsIgnoreCase(commissionOrderTempDto.getCurrency())) {
            commissionOrderTempDto.setAmountAUD(commissionOrderTempDto.getAmount());
            commissionOrderTempDto.setAmountCNY(roundHalfUp2(commissionOrderTempDto.getAmount() * exchangeRate));
            commissionOrderTempDto.setPerAmountAUD(commissionOrderTempDto.getPerAmount());
            commissionOrderTempDto.setPerAmountCNY(roundHalfUp2(commissionOrderTempDto.getPerAmount() * exchangeRate));
            commissionOrderTempDto.setExpectAmountAUD(commissionOrderTempDto.getExpectAmount());
            commissionOrderTempDto
                    .setExpectAmountCNY(roundHalfUp2(commissionOrderTempDto.getExpectAmount() * exchangeRate));
            commissionOrderTempDto.setDiscountAUD(commissionOrderTempDto.getDiscount());
        }
        if ("CNY".equalsIgnoreCase(commissionOrderTempDto.getCurrency())) {
            commissionOrderTempDto.setAmountAUD(roundHalfUp2(commissionOrderTempDto.getAmount() / exchangeRate));
            commissionOrderTempDto.setAmountCNY(commissionOrderTempDto.getAmount());
            commissionOrderTempDto.setPerAmountAUD(roundHalfUp2(commissionOrderTempDto.getPerAmount() / exchangeRate));
            commissionOrderTempDto.setPerAmountCNY(commissionOrderTempDto.getPerAmount());
            commissionOrderTempDto
                    .setExpectAmountAUD(roundHalfUp2(commissionOrderTempDto.getExpectAmount() / exchangeRate));
            commissionOrderTempDto.setExpectAmountCNY(commissionOrderTempDto.getExpectAmount());
            commissionOrderTempDto.setDiscountAUD(roundHalfUp2(commissionOrderTempDto.getDiscount() / exchangeRate));
        }
        return commissionOrderTempDto;
    }

    @Override
    @Transactional(rollbackFor = ServiceException.class)
    public Integer addCommissionInfoById(int id, int installment_num) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            commissionOrderDao.lockServiceOrder(id);
            if (commissionOrderDao.getCommissionStateById(id, installment_num) != null)
                return 1;
            if (commissionOrderDao.addCommissionInfoById(id) <= 0)
                throw new ServiceException("没有可用于新增分期的佣金订单。");
            return 1;

        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }

    }

    /*
    根据服务和分期数删除
    */
    @Override
    public int deleteCommissionOrderInfoById(int serviceOrderId, int installmentNum) throws ServiceException {
        if (serviceOrderId <= 0) {
            ServiceException se = new ServiceException("id error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
//            CommissionInfoDO infoDO = commissionOrderDao.getCommissionStateById(installmentNum, installmentNum);
//            if (infoDO.getState().equals("PENDING")) {
                return commissionOrderDao.deleteCommissionOrderInfoById(serviceOrderId, installmentNum);
//            }
//            return 1;

        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }


    @Override
    @Transactional(rollbackFor = ServiceException.class)
    public int setinstallmentById(int id, int installment) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            return commissionOrderDao.setinstallmentById(id, installment);

        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }

    @Override
    public int setinstallmentDueDateById(int id, int installment_num, Date installmentDueDate) throws ServiceException {
        if (id <= 0) {
            ServiceException se = new ServiceException("id is error !");
            se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
            throw se;
        }
        try {
            CommissionInfoDO infoDO = commissionOrderDao.getCommissionStateById(id, installment_num);
            if (infoDO.getState().equals("PENDING")) {
                return commissionOrderDao.setinstallmentDueDateById(id, installment_num, installmentDueDate);
            }
            return 1;

        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
            throw se;
        }
    }
    
    @Override
    @Transactional(rollbackFor = ServiceException.class)
	public int confirmByInvoiceNo(String invoiceNo) throws ServiceException {
		if (StringUtil.isEmpty(invoiceNo)) {
			ServiceException se = new ServiceException("invoiceNo is null !");
			se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
			throw se;
		}
		int i = 0;
		String orderIds = invoiceDAO.getSchoolIdsByInvoiceNo(invoiceNo);
		if (StringUtil.isEmpty(orderIds)) {
			ServiceException se = new ServiceException("orderIds is null !");
			se.setCode(ErrorCodeEnum.DATA_ERROR.code());
			throw se;
		}
		String[] idArray = orderIds.split(",");
		for (String orderId : idArray)
			i += commissionOrderDao.confirm(Integer.parseInt(orderId), invoiceNo);
		return i;

	}

    @Override
    public List<CommissionOrderReportDTO> listCommissionOrderReportSubtractGst(String startDate, String endDate, String dateType, String dateMethod, Integer regionId, Integer adviserId, List<String> adviserIdList) throws ServiceException {
        List<CommissionOrderReportDO> commissionOrderReportDoList = new ArrayList<>();
        List<CommissionOrderReportDTO> commissionOrderReportDtoList = new ArrayList<>();
        try {
            commissionOrderReportDoList = commissionOrderDao.listCommissionOrderReportSubtractGst(startDate,
                    theDateTo23_59_59(endDate), dateType, dateMethod, regionId, adviserId, adviserIdList);
            if (commissionOrderReportDoList == null)
                return null;
            commissionOrderReportDoList.forEach(commissionOrderReportDo -> commissionOrderReportDtoList
                    .add(mapper.map(commissionOrderReportDo, CommissionOrderReportDTO.class)));
            return commissionOrderReportDtoList;
        } catch (Exception e) {
            ServiceException se = new ServiceException(e);
            se.setCode(ErrorCodeEnum.EXECUTE_ERROR.code());
            throw se;
        }
    }

    @Override
    public CommissionOrderDTO getCommissionOrderByServiceOrderId(Integer serviceOrderId) {
        CommissionOrderListDO commissionOrderById = commissionOrderDao.getFirstCommissionOrderByServiceOrderId(serviceOrderId);
        if (ObjectUtil.isNotNull(commissionOrderById)) {
            return mapper.map(commissionOrderById, CommissionOrderDTO.class);
        }
        return null;
    }
}

