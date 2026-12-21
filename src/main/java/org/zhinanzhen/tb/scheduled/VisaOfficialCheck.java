package org.zhinanzhen.tb.scheduled;


import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.ikasoa.core.ErrorCodeEnum;
import com.ikasoa.core.utils.ObjectUtil;
import com.ikasoa.core.utils.StringUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hssf.usermodel.HSSFCell;
import org.apache.poi.hssf.usermodel.HSSFRow;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Row;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.zhinanzhen.b.controller.BaseCommissionOrderController;
import org.zhinanzhen.b.dao.*;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.ServiceService;
import org.zhinanzhen.b.service.VisaOfficialService;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.tb.dao.AdminUserDAO;
import org.zhinanzhen.tb.dao.AdviserDAO;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.service.ServiceException;
import org.zhinanzhen.tb.utils.SendEmailUtil;
import org.zhinanzhen.tb.utils.WXWorkAPI;

import javax.annotation.Resource;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@EnableScheduling
@Slf4j
public class VisaOfficialCheck {

    private final Executor executor;

    @Resource
    private ServiceOrderDAO serviceOrderDAO;

    @Resource
    private VisaOfficialDao visaOfficialDao;

    @Resource
    private ServicePackageDAO servicePackageDAO;

    @Resource
    private VisaOfficialService visaOfficialService;

    @Resource
    private SchoolInstitutionLocationDAO schoolInstitutionLocationDAO;

    @Resource
    private SchoolInstitutionDAO schoolInstitutionDAO;

    @Resource
    private SchoolCourseDAO schoolCourseDAO;

    @Resource
    private ServiceDAO serviceDAO;

    @Resource
    private AdminUserDAO adminUserDAO;

    @Resource
    private AdviserDAO adviserDAO;

    @Value("${weiban.crop_id}")
    private String weibanCropId;

    @Value("${weiban.secret}")
    private String weibanSecret;

    @Value("${currentEnvironment}")
    private String currentEnvironment;

    @Resource
    private RestTemplate restTemplate;

    @Resource
    private QywxExternalUserDAO qywxExternalUserDAO;

    @Resource
    private ServicePackagePriceDAO servicePackagePriceDAO;

    @Resource
    private ServiceOrderService serviceOrderService;

    @Autowired
    public VisaOfficialCheck(Executor executor) {
        this.executor = executor;
    }

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 4 18 * ?")
    public void visaOfficialExcel() {
        String excelFilePath = System.getProperty("java.io.tmpdir") + File.separator + "temp_visa_report.xls";
        visaOfficialExcel(new File(excelFilePath), true);
    }

    /**
     * 生成文案佣金订单Excel；sendEmail为true时沿用定时任务的收件人发送邮件。
     */
    public void visaOfficialExcel(File excelFile, boolean sendEmail) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            Calendar calendar = Calendar.getInstance();

            // 设置为上个月的第一天 00:00:00
            calendar.add(Calendar.MONTH, -1);
            calendar.set(Calendar.DAY_OF_MONTH, 1);
            calendar.set(Calendar.HOUR_OF_DAY, 0);
            calendar.set(Calendar.MINUTE, 0);
            calendar.set(Calendar.SECOND, 0);

            String startStr = sdf.format(calendar.getTime());

            // 获取上个月的最后一天 23:59:59
            calendar.set(Calendar.DAY_OF_MONTH, calendar.getActualMaximum(Calendar.DAY_OF_MONTH));
            calendar.set(Calendar.HOUR_OF_DAY, 23);
            calendar.set(Calendar.MINUTE, 59);
            calendar.set(Calendar.SECOND, 59);

            String endStr = sdf.format(calendar.getTime());
            List<VisaOfficialDTO> officialList = visaOfficialService.listVisaForDown(null, null, null, startStr, endStr, null,
                    null, null, null, null, null);
            writeVisaOfficialExcel(excelFile, officialList == null ? Collections.emptyList() : officialList, sdf);

            // 定时任务才发送邮件，手动测试只导出文件。
            if (sendEmail) {
                SendEmailUtil.sendExcel(
                        "jacey.ji@zhinanzhen.org",
                        "VISA 报告",
                        "附件为最新生成的 VISA 报告，请查阅。",
                        excelFile
                );
                SendEmailUtil.sendExcel(
                        "vera.tang@zhinanzhen.org",
                        "VISA 报告",
                        "附件为最新生成的 VISA 报告，请查阅。",
                        excelFile
                );
            }
        } catch (Exception e) {
            log.error("visaOfficialExcel 定时任务执行失败: {}", e.getMessage(), e);
        }
    }

    private void writeVisaOfficialExcel(File excelFile, List<VisaOfficialDTO> officialList, SimpleDateFormat sdf)
            throws IOException, ServiceException {
        try (InputStream template = getClass().getResourceAsStream("/officialVisa.xls");
                HSSFWorkbook wb = new HSSFWorkbook(template)) {
            HSSFSheet sheet = wb.getSheetAt(0);
            HSSFRow header = sheet.getRow(0);
            // 在“买保险”后插入保险公司名称，保留后续列的表头和列宽。
            for (int column = header.getLastCellNum() - 1; column >= 29; column--) {
                HSSFCell source = header.getCell(column);
                HSSFCell target = header.getCell(column + 1, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                target.setCellValue(source.getStringCellValue());
                target.setCellStyle(source.getCellStyle());
                sheet.setColumnWidth(column + 1, sheet.getColumnWidth(column));
            }
            HSSFCell insuranceHeader = header.getCell(29);
            insuranceHeader.setCellValue("保险公司名称");
            insuranceHeader.setCellStyle(header.getCell(28).getCellStyle());
            sheet.setColumnWidth(29, 18 * 256);
            HSSFCell assessmentHeader = header.createCell(37);
            assessmentHeader.setCellValue("职评评估机构");
            assessmentHeader.setCellStyle(header.getCell(36).getCellStyle());
            sheet.setColumnWidth(37, 25 * 256);

            int rowIndex = 1;
            List<ServicePackagePriceDO> servicePackagePriceDOS = servicePackagePriceDAO.list(null, null, 0, 999);
            Map<Integer, ServicePackagePriceDO> servicePackagePriceDOMap = servicePackagePriceDOS.stream().collect(Collectors.toMap(ServicePackagePriceDO::getServiceId, Function.identity()));

            for (VisaOfficialDTO visaDTO : officialList) {
                // 先检查父订单再创建Excel行，避免跳过时留下不完整的数据。
                ServiceOrderDTO order = visaDTO.getServiceOrder();
                int applicantParentId = order.getApplicantParentId();
                ServiceOrderDTO parentServiceOrder = null;
                if (applicantParentId > 0) {
                    parentServiceOrder = serviceOrderService.getServiceOrderById(applicantParentId);
                    if (parentServiceOrder == null) {
                        log.warn("[visaOfficialExcel] 父订单不存在，跳过佣金单：visaOfficialId={}, serviceOrderId={}, applicantParentId={}",
                                visaDTO.getId(), visaDTO.getServiceOrderId(), applicantParentId);
                        continue;
                    }
                }
                ServiceOrderDTO orderDetails = serviceOrderService.getServiceOrderById(visaDTO.getServiceOrderId());
                if (orderDetails == null) {
                    orderDetails = order;
                }
                Integer parentOrderId = visaDTO.getParentIdNew();
                if (parentOrderId == null) {
                    parentOrderId = orderDetails.getParentIdNew();
                }

                HSSFRow row = sheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(visaDTO.getId());
                row.createCell(1).setCellValue(visaDTO.getServiceOrderId());
                HSSFCell parentOrderCell = row.createCell(2);
                if (parentOrderId != null && parentOrderId > 0) {
                    parentOrderCell.setCellValue(parentOrderId);
                } else if (applicantParentId > 0) {
                    parentOrderCell.setCellValue(applicantParentId);
                }
                row.createCell(3).setCellValue(visaDTO.getHandlingDate() == null ? "" : sdf.format(visaDTO.getHandlingDate()));
                row.createCell(4).setCellValue(sdf.format(order.getGmtCreate()));
                row.createCell(5).setCellValue(visaDTO.getUserName());
                String applicantFullName = (visaDTO.getApplicant() != null && !visaDTO.getApplicant().isEmpty())
                        ? StringUtil.merge(visaDTO.getApplicant().get(0).getFirstname(), " ", visaDTO.getApplicant().get(0).getSurname()) : "";
                row.createCell(6).setCellValue(applicantFullName);
                row.createCell(7).setCellValue(visaDTO.getReceiveDate() == null ? "" : sdf.format(visaDTO.getReceiveDate()));
                row.createCell(8).setCellValue(visaDTO.getCurrency());
                row.createCell(9).setCellValue(visaDTO.getExchangeRate());
                row.createCell(10).setCellValue(visaDTO.getReceiveTypeName());

                String servicePackageType = "";
                if (parentServiceOrder != null && "SIV".equals(parentServiceOrder.getType())) {
                    String type = order.getServicePackage().getType();
                    switch (type) {
                        case "CA":
                            type = "职业评估";
                            break;
                        case "EOI":
                            type = "EOI";
                            break;
                        case "VA":
                            type = "签证申请";
                            break;
                        case "TM":
                            type = "提名";
                            break;
                        case "ZD":
                            type = "州担";
                            break;
                        default:
                            break;
                    }
                    if ("EOI".equalsIgnoreCase(type)) {
                        ServiceDO serviceById = serviceDAO.getServiceById(order.getServicePackage().getServiceId());
                        type = type + "-" + serviceById.getCode();
                    }
                    servicePackageType = "-" + type;
                }
                row.createCell(11).setCellValue(StringUtil.merge(order.getService().getName(), "-", visaDTO.getServiceCode(), servicePackageType));
                ServicePackagePriceDO servicePackagePriceDO = servicePackagePriceDOMap.get(visaDTO.getServiceId());
                HSSFCell servicePriceCell = row.createCell(12);
                if (ObjectUtil.isNotNull(servicePackagePriceDO)) {
                    servicePriceCell.setCellValue(servicePackagePriceDO.getMaxPrice());
                }
                row.createCell(13).setCellValue(visaDTO.getAdviserName());
                row.createCell(14).setCellValue(visaDTO.getOfficialName());
                row.createCell(15).setCellValue(visaDTO.getMaraName() == null ? "" : visaDTO.getMaraName());
                row.createCell(16).setCellValue(visaDTO.getTotalPerAmountAUD());
                row.createCell(17).setCellValue(visaDTO.getTotalAmountCNY());
                row.createCell(18).setCellValue(visaDTO.getPredictCommissionAmount() + "");
                row.createCell(19).setCellValue(visaDTO.getCommissionAmount() == null ? "" : visaDTO.getCommissionAmount() + "");
                row.createCell(20).setCellValue(visaDTO.getPredictCommission() == null ? "" : visaDTO.getPredictCommission() + "");
                row.createCell(21).setCellValue(visaDTO.getPredictCommissionCNY() == null ? "" : visaDTO.getPredictCommissionCNY() + "");
                double extraAmount = visaDTO.getExtraAmount() == null ? 0 : visaDTO.getExtraAmount();
                row.createCell(22).setCellValue(extraAmount);
                double basicAmount = extraAmount == 0 || visaDTO.getCommissionAmount() == null
                        ? 0 : Math.max(0, visaDTO.getCommissionAmount() - extraAmount);
                row.createCell(23).setCellValue(basicAmount);

                double additionalAmount2A = 0.00; // 带配偶
                double additionalAmountXA = 0.00; // 带孩子
                ServiceDO serviceById = serviceDAO.getServiceById(orderDetails.getServiceId());
                if (ObjectUtil.isNotNull(serviceById) && serviceById.getCode().contains("500")) {
                    if ("2A".equalsIgnoreCase(orderDetails.getPeopleType())) {
                        additionalAmount2A = 50.00;
                    }
                    if ("XA".equalsIgnoreCase(orderDetails.getPeopleType())) {
                        additionalAmountXA = 25.00;
                    }
                    if ("XB".equalsIgnoreCase(orderDetails.getPeopleType())) {
                        additionalAmount2A = 50.00;
                        additionalAmountXA = 25.00;
                    }
                }
                row.createCell(24).setCellValue(additionalAmountXA);
                row.createCell(25).setCellValue(additionalAmount2A);
                row.createCell(26).setCellValue(additionalAmountXA / visaDTO.getExchangeRate());
                row.createCell(27).setCellValue(additionalAmount2A / visaDTO.getExchangeRate());
                String isInsuranceCompany = orderDetails.getIsInsuranceCompany();
                row.createCell(28).setCellValue(isInsuranceCompany == null ? "" : ("1".equalsIgnoreCase(isInsuranceCompany) ? "是" : "否"));
                InsuranceCompanyDO insuranceCompany = orderDetails.getInsuranceCompanyDO();
                row.createCell(29).setCellValue(insuranceCompany == null ? "" : insuranceCompany.getName());
                row.createCell(30).setCellValue(visaDTO.getPredictCommissionCNY() == null ? 0 : visaDTO.getPredictCommissionCNY());
                row.createCell(31).setCellValue(visaDTO.getPredictCommission() == null ? 0 : visaDTO.getPredictCommission());
                row.createCell(32).setCellValue(visaDTO.getRefundAmount());
                row.createCell(33).setCellValue(visaDTO.getBingDingAmount());
                row.createCell(34).setCellValue(visaDTO.isMerged() ? "是" : "否");
                String states = visaDTO.getState() == null ? "" : visaDTO.getState();
                if (states.equalsIgnoreCase("REVIEW"))
                    states = "待确认";
                row.createCell(35).setCellValue(states.equalsIgnoreCase("COMPLETE") ? "已确认" : states);
                String settlementPhase = StringUtil.isNotEmpty(visaDTO.getStage()) ? visaDTO.getStage()
                        : orderDetails.getCompletionPhase();
                row.createCell(36).setCellValue(settlementPhase == null ? "" : settlementPhase);
                String assessmentInstitution = orderDetails.getAssessmentInstitution();
                row.createCell(37).setCellValue(assessmentInstitution == null ? "" : assessmentInstitution);
            }

            File parentDirectory = excelFile.getParentFile();
            if (parentDirectory != null && !parentDirectory.isDirectory()
                    && !parentDirectory.mkdirs() && !parentDirectory.isDirectory()) {
                throw new IOException("无法创建Excel导出目录: " + parentDirectory.getAbsolutePath());
            }

            try (FileOutputStream out = new FileOutputStream(excelFile)) {
                wb.write(out);
            }
        }
    }

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 3 * * ?")
    public void visaOfficialCheckEverDay() {
        // 获取当前日期
        LocalDate currentDate = LocalDate.now();
        // 计算三天前的日期
        LocalDate threeDaysAgo = currentDate.minusDays(30);
        LocalDate localDate = currentDate.plusDays(1);
        // 创建一个 DateTimeFormatter 对象来格式化日期
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        // 格式化日期并输出
        String beforeFormat = threeDaysAgo.format(formatter);
        String nowDate = localDate.format(formatter);
        boolean isSIV = false;
        boolean isNSV = false;
        List<ServiceOrderDO> tmpServiceOrder = serviceOrderDAO.getTmpServiceOrder(beforeFormat, nowDate);
        for (ServiceOrderDO e : tmpServiceOrder) {
            isSIV = "SIV".equalsIgnoreCase(e.getType());
            isNSV = "NSV".equalsIgnoreCase(e.getType());
            if (e.getApplicantParentId() > 0) {
                ServiceOrderDO serviceOrderById = serviceOrderDAO.getServiceOrderById(e.getApplicantParentId());
                if (ObjectUtil.isNotNull(serviceOrderById)) {
                    isSIV = "SIV".equalsIgnoreCase(serviceOrderById.getType());
                    isNSV = "NSV".equalsIgnoreCase(serviceOrderById.getType());
                }
                if (isSIV) {
                    ServicePackageDO servicePackageDO = servicePackageDAO.getById(e.getServicePackageId());
                    if (ObjectUtil.isNotNull(servicePackageDO)) {
                        String type = servicePackageDO.getType();
                        if (!"VA".equalsIgnoreCase(type) && !"EOI".equalsIgnoreCase(type)) {
                            continue;
                        }
                    }
                }
                if (isNSV) {
                    ServicePackageDO servicePackageDO = servicePackageDAO.getById(e.getServicePackageId());
                    if (ObjectUtil.isNotNull(servicePackageDO)) {
                        String type = servicePackageDO.getType();
                        if (!"VA".equalsIgnoreCase(type) && !"TM".equalsIgnoreCase(type)) {
                            continue;
                        }
                    }
                }
            }
            VisaOfficialDO visaOfficialDO = visaOfficialDao.getByServiceOrderId(e.getId());
            if (ObjectUtil.isNull(visaOfficialDO)) {
                ServiceOrderDO serviceOrderById = serviceOrderDAO.getServiceOrderById(e.getId());
                VisaOfficialDTO visaDto = new VisaOfficialDTO();
                visaDto.setState(BaseCommissionOrderController.ReviewKjStateEnum.PENDING.toString());
                visaDto.setUserId(serviceOrderById.getUserId());
                visaDto.setCode(UUID.randomUUID().toString());
                visaDto.setHandlingDate(new Date());
                visaDto.setReceiveTypeId(serviceOrderById.getReceiveTypeId());
                visaDto.setReceiveDate(serviceOrderById.getReceiveDate());
                visaDto.setServiceId(serviceOrderById.getServiceId());
                visaDto.setServiceOrderId(serviceOrderById.getId());
                visaDto.setInstallment(serviceOrderById.getInstallment());
                visaDto.setPaymentVoucherImageUrl1(serviceOrderById.getPaymentVoucherImageUrl1());
                visaDto.setPaymentVoucherImageUrl2(serviceOrderById.getPaymentVoucherImageUrl2());
                visaDto.setPaymentVoucherImageUrl3(serviceOrderById.getPaymentVoucherImageUrl3());
                visaDto.setPaymentVoucherImageUrl4(serviceOrderById.getPaymentVoucherImageUrl4());
                visaDto.setPaymentVoucherImageUrl5(serviceOrderById.getPaymentVoucherImageUrl5());
                visaDto.setVisaVoucherImageUrl(serviceOrderById.getVisaVoucherImageUrl());
                visaDto.setPerAmount(serviceOrderById.getPerAmount());
                visaDto.setAmount(serviceOrderById.getAmount());
                if (visaDto.getPerAmount() < visaDto.getAmount()) {
                    log.info("本次应收款(" + visaDto.getPerAmount() + ")不能小于本次已收款(" + visaDto.getAmount() + ")!");
                }
                visaDto.setCurrency(serviceOrderById.getCurrency());
                visaDto.setExchangeRate(serviceOrderById.getExchangeRate());
                visaDto.setDiscount(visaDto.getPerAmount() - visaDto.getAmount());
//                visaDto.setInvoiceNumber(serviceOrderById.getInvoiceNumber());
                visaDto.setAdviserId(serviceOrderById.getAdviserId());
                visaDto.setMaraId(serviceOrderById.getMaraId());
                visaDto.setOfficialId(serviceOrderById.getOfficialId());
                visaDto.setRemarks(serviceOrderById.getRemarks());
                double commission = visaDto.getAmount();
                if ("CNY".equals(serviceOrderById.getCurrency())) {
                    BigDecimal bigDecimal = BigDecimal.valueOf(commission);
                    BigDecimal bigDecimalExc = BigDecimal.valueOf(serviceOrderById.getExchangeRate());
                    BigDecimal divide = bigDecimal.divide(bigDecimalExc, 4, RoundingMode.HALF_UP);
                    commission = divide.doubleValue();
                }
                visaDto.setGst(commission / 11);
                visaDto.setDeductGst(commission - visaDto.getGst());
                visaDto.setBonus(visaDto.getDeductGst() * 0.1);
                visaDto.setExpectAmount(commission);

                double _perAmount = 0.00;
                double _amount = 0.00;
                visaDto.setState(BaseCommissionOrderController.ReviewKjStateEnum.REVIEW.toString()); // 第一笔单子直接进入财务审核状态
//                if (StringUtil.isNotEmpty(verifyCode))// 只给第一笔赋值verifyCode
//                    visaDto.setVerifyCode(verifyCode.replace("$", "").replace("#", "").replace(" ", ""));
                visaDto.setKjApprovalDate(new Date());
                try {
                    visaOfficialService.addVisa(visaDto);
                } catch (ServiceException ex) {
                    throw new RuntimeException(ex);
                }
                log.info("当前未生成文案佣金订单的订单编号为：------------------------------{}", e.getId());
            }
        }
    }

//    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 2 1 * *")
    public void visaOfficialOVSTCreate() {
        // 获取今天的日期
        LocalDate today = LocalDate.now();

        // 获取本月的第一天，然后减去一个月来获取上个月的第一天
        LocalDate firstDayOfLastMonth = today.with(TemporalAdjusters.firstDayOfMonth()).minusMonths(1);

        // 获取本月的第一天，然后减去一天来获取上个月的最后一天（因为上个月的最后一天就是本月第一天的前一天）
        LocalDate lastDayOfLastMonth = today.with(TemporalAdjusters.firstDayOfMonth()).minusDays(1);

        // 创建上个月第一天的开始时间（00:00:00）
        LocalDateTime startOfLastMonth = LocalDateTime.of(firstDayOfLastMonth, LocalTime.MIDNIGHT);

        // 创建上个月最后一天的结束时间（假设为23:59:59）
        LocalDateTime endOfLastMonth = LocalDateTime.of(lastDayOfLastMonth, LocalTime.of(23, 59, 59));

        // 定义日期时间格式化器
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        // 格式化并打印上个月的第一天和最后一天的时间
        String StartOfLastMonth = startOfLastMonth.format(formatter);
        String EndOfLastMonth = endOfLastMonth.format(formatter);
        System.out.println("Start of last month: " + startOfLastMonth.format(formatter));
        System.out.println("End of last month: " + endOfLastMonth.format(formatter));
        List<ServiceOrderDO> serviceOrderDOS = serviceOrderDAO.listServiceOrder(null, null, "OVST", null, null, null, null,
                null, null, null, null,
                null, null, StartOfLastMonth,
                EndOfLastMonth, null, null, null, null, null,
                null, null, null, null, null, null
                , null, null, null, null, null
                , null, null, null, null, 0, 9999, null, null, null, null, null, null, false);
        for (ServiceOrderDO e : serviceOrderDOS) {
            try {
                if ("PAID".equals(e.getState()) || "COMPLETE".equals(e.getState()) || "CLOSE".equals(e.getState())) {
                    VisaOfficialDO visaOfficialDOTmp = visaOfficialDao.getByServiceOrderId(e.getId());
                    if (ObjectUtil.isNotNull(visaOfficialDOTmp)) {
                        log.info("当前文案佣金订单已创建------------" + e.getId());
                        continue;
                    }
                    VisaOfficialDO visaOfficialDO = buildVisaOfficialDo(e);
                    SchoolInstitutionLocationDO schoolInstitutionLocationDO = schoolInstitutionLocationDAO.getById(e.getSchoolInstitutionLocationId());
                    SchoolInstitutionDO schoolInstitution = schoolInstitutionDAO.getSchoolInstitutionByCode(schoolInstitutionLocationDO.getProviderCode());
                    if ("Government".equals(schoolInstitution.getInstitutionType())) {
                        List<String> publicTafeCode = new ArrayList<String>() {
                            {
                                this.add("03020E");
                                this.add("00591E");
                                this.add("01505M");
                                this.add("00092B");
                                this.add("03041M");
                                this.add("00020G");
                                this.add("01723A");
                                this.add("00724G");
                                this.add("00012G");
                                this.add("02411J");
                                this.add("00881F");
                                this.add("01985A");
                                this.add("00011G");
                                this.add("001218G");
                                this.add("00001K");
                            }
                        };
                        visaOfficialDO.setPredictCommissionCNY(200.00);
                        visaOfficialDO.setPredictCommission(visaOfficialDO.getPredictCommissionCNY() / visaOfficialDO.getExchangeRate());
                        if (publicTafeCode.contains(schoolInstitution.getCode())) {
                            visaOfficialDO.setPredictCommissionCNY(80.00);
                            visaOfficialDO.setPredictCommission(visaOfficialDO.getPredictCommissionCNY() / visaOfficialDO.getExchangeRate());
                        }
                    }
                    if ("Private".equals(schoolInstitution.getInstitutionType())) {
                        SchoolInstitutionListDTO schoolInstitutionInfo = schoolCourseDAO.getSchoolInstitutionInfoByCourseId(e.getCourseId());
                        SchoolCourseDO schoolCourseDO = schoolInstitutionInfo.getSchoolCourseDO();
                        if ("VET".equals(schoolCourseDO.getCourseSector())) {
                            visaOfficialDO.setPredictCommissionCNY(20.00);
                            visaOfficialDO.setPredictCommission(visaOfficialDO.getPredictCommissionCNY() / visaOfficialDO.getExchangeRate());
                        }
                        if ("Higher Education".equals(schoolCourseDO.getCourseSector())) {
                            visaOfficialDO.setPredictCommissionCNY(40.00);
                            visaOfficialDO.setPredictCommission(visaOfficialDO.getPredictCommissionCNY() / visaOfficialDO.getExchangeRate());
                        }
                    }
                    visaOfficialDao.addVisa(visaOfficialDO);
                }
            } catch (Exception ex) {
                log.info("当前生成失败的订单id为---------------------" + e.getId());
                ex.printStackTrace();
            }
        }
    }

    // 每周日和周一北京时间凌晨1点20分触发
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 20 1 * * MON", zone = "Asia/Shanghai")
    public void orderStatistics() {
        String taskId = UUID.randomUUID().toString();
        log.info("[orderStatistics][{}] 定时任务触发，准备提交线程池，调度线程={}",
                taskId, Thread.currentThread().getName());
        try {
            executor.execute(() -> executeOrderStatistics(taskId));
            log.info("[orderStatistics][{}] 已提交线程池", taskId);
        } catch (Exception e) {
            log.error("[orderStatistics][{}] 提交线程池失败", taskId, e);
        }
    }

    private void executeOrderStatistics(String taskId) {
        long startMillis = System.currentTimeMillis();
        log.info("[orderStatistics][{}] 开始执行，业务线程={}，currentEnvironment={}",
                taskId, Thread.currentThread().getName(), currentEnvironment);
        try {
            LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
            LocalDate lastSunday = today.with(TemporalAdjusters.previous(DayOfWeek.SUNDAY));
            LocalDate lastMonday = lastSunday.minusDays(6);
            LocalDateTime startOfWeek = LocalDateTime.of(lastMonday, LocalTime.MIDNIGHT);
            LocalDateTime endOfWeek = LocalDateTime.of(lastSunday, LocalTime.of(23, 59, 59));
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            String startOfLastWeek = startOfWeek.format(formatter);
            String endOfLastWeek = endOfWeek.format(formatter);

            log.info("[orderStatistics][{}] 统计日期={}，查询范围={} 至 {}",
                    taskId, today, startOfLastWeek, endOfLastWeek);

            List<ServiceOrderDO> serviceOrderDOS = serviceOrderDAO.listServiceOrder(startOfLastWeek, endOfLastWeek,
                    null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null, null,
                    null, 0, null, null, null, null, null, null, null, 0, 9999,
                    null, null, null, null, null, null, null);
            if (serviceOrderDOS == null) {
                log.warn("[orderStatistics][{}] 订单查询结果为null，按空列表继续执行", taskId);
                serviceOrderDOS = Collections.emptyList();
            }
            log.info("[orderStatistics][{}] 订单查询完成，共{}条", taskId, serviceOrderDOS.size());

            List<ServiceOrderDO> validOrders = serviceOrderDOS.stream()
                    .filter(Objects::nonNull)
                    .filter(order -> !"OVST".equals(order.getType()))
                    .collect(Collectors.toList());
            log.info("[orderStatistics][{}] 排除空订单和OVST订单后剩余{}条", taskId, validOrders.size());

            Map<String, List<ServiceOrderDO>> eoiCountMap = new HashMap<>();
            for (ServiceOrderDO order : validOrders) {
                try {
                    ServiceDO service = serviceDAO.getServiceById(order.getServiceId());
                    ServicePackageDO servicePackage = servicePackageDAO.getById(order.getServicePackageId());
                    if (service == null) {
                        log.warn("[orderStatistics][{}] EOI统计跳过订单：orderId={}，serviceId={}不存在",
                                taskId, order.getId(), order.getServiceId());
                        continue;
                    }

                    String eoiName = null;
                    if (service.getCode() != null && service.getCode().contains("EOI")) {
                        eoiName = service.getName() + "-" + service.getCode();
                    }
                    if (servicePackage != null && "EOI".equals(servicePackage.getType())) {
                        eoiName = service.getCode() + "-EOI";
                    }
                    if (eoiName != null) {
                        eoiCountMap.computeIfAbsent(eoiName, key -> new ArrayList<>()).add(order);
                    }
                } catch (Exception e) {
                    log.error("[orderStatistics][{}] EOI统计订单失败，已跳过：orderId={}，serviceId={}，servicePackageId={}",
                            taskId, order.getId(), order.getServiceId(), order.getServicePackageId(), e);
                }
            }

            Map<String, List<ServiceOrderDO>> sortedEoiMap = eoiCountMap.entrySet().stream()
                    .sorted(Map.Entry.<String, List<ServiceOrderDO>>comparingByValue(
                            Comparator.comparingInt(List::size)).reversed())
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                            (oldValue, newValue) -> oldValue, LinkedHashMap::new));
            StringBuilder eoiWeekStr = new StringBuilder("上周eoi总数：");
            int eoiIndex = 1;
            for (Map.Entry<String, List<ServiceOrderDO>> entry : sortedEoiMap.entrySet()) {
                eoiWeekStr.append("\n").append(eoiIndex++).append(".").append(entry.getKey())
                        .append(":").append(entry.getValue().size()).append("个");
            }
            log.info("[orderStatistics][{}] EOI统计完成，共{}个分类", taskId, sortedEoiMap.size());

            Map<String, List<ServiceOrderDO>> careerAssessmentMap = new HashMap<>();
            for (ServiceOrderDO order : validOrders) {
                try {
                    ServiceDO service = serviceDAO.getServiceById(order.getServiceId());
                    ServicePackageDO servicePackage = servicePackageDAO.getById(order.getServicePackageId());
                    if (service == null) {
                        log.warn("[orderStatistics][{}] 职业评估统计跳过订单：orderId={}，serviceId={}不存在",
                                taskId, order.getId(), order.getServiceId());
                        continue;
                    }

                    String careerAssessmentName = null;
                    if ("职评".equals(service.getCode())) {
                        careerAssessmentName = service.getName() + "-" + service.getCode();
                    }
                    if (servicePackage != null && "CA".equals(servicePackage.getType())) {
                        careerAssessmentName = service.getCode() + "-职业评估";
                    }
                    if (careerAssessmentName != null) {
                        careerAssessmentMap.computeIfAbsent(careerAssessmentName, key -> new ArrayList<>()).add(order);
                    }
                } catch (Exception e) {
                    log.error("[orderStatistics][{}] 职业评估统计订单失败，已跳过：orderId={}，serviceId={}，servicePackageId={}",
                            taskId, order.getId(), order.getServiceId(), order.getServicePackageId(), e);
                }
            }

            Map<String, List<ServiceOrderDO>> sortedCareerAssessmentMap = careerAssessmentMap.entrySet().stream()
                    .sorted(Map.Entry.<String, List<ServiceOrderDO>>comparingByValue(
                            Comparator.comparingInt(List::size)).reversed())
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                            (oldValue, newValue) -> oldValue, LinkedHashMap::new));
            StringBuilder careerAssessmentWeekStr = new StringBuilder("上周职业评估名称：");
            int careerAssessmentIndex = 1;
            for (Map.Entry<String, List<ServiceOrderDO>> entry : sortedCareerAssessmentMap.entrySet()) {
                careerAssessmentWeekStr.append("\n").append(careerAssessmentIndex++).append(".")
                        .append(entry.getKey()).append(":").append(entry.getValue().size()).append("个");
            }
            log.info("[orderStatistics][{}] 职业评估统计完成，共{}个分类",
                    taskId, sortedCareerAssessmentMap.size());

            Map<Integer, List<ServiceOrderDO>> groupByService = validOrders.stream()
                    .collect(Collectors.groupingBy(ServiceOrderDO::getServiceId));
            Iterator<Map.Entry<Integer, List<ServiceOrderDO>>> groupIterator = groupByService.entrySet().iterator();
            while (groupIterator.hasNext()) {
                Map.Entry<Integer, List<ServiceOrderDO>> entry = groupIterator.next();
                try {
                    ServiceDO service = serviceDAO.getServiceById(entry.getKey());
                    if (service == null) {
                        log.warn("[orderStatistics][{}] TOP10统计移除serviceId={}：服务不存在，关联订单数={}",
                                taskId, entry.getKey(), entry.getValue().size());
                        groupIterator.remove();
                        continue;
                    }
                    if ("独立技术移民".equals(service.getName())) {
                        entry.setValue(entry.getValue().stream()
                                .filter(order -> "SIV".equals(order.getType()))
                                .collect(Collectors.toList()));
                    }
                } catch (Exception e) {
                    log.error("[orderStatistics][{}] TOP10预处理失败，已移除该分类：serviceId={}",
                            taskId, entry.getKey(), e);
                    groupIterator.remove();
                }
            }

            Map<Integer, List<ServiceOrderDO>> sortedByListSize = groupByService.entrySet().stream()
                    .sorted(Map.Entry.<Integer, List<ServiceOrderDO>>comparingByValue(
                            Comparator.comparingInt(List::size)).reversed())
                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                            (oldValue, newValue) -> oldValue, LinkedHashMap::new));

            StringBuilder orderWeekTopStr = new StringBuilder("上周服务内容数量TOP10：");
            int orderWeekTopIndex = 1;
            int orderWeekCount = 0;
            for (Map.Entry<Integer, List<ServiceOrderDO>> entry : sortedByListSize.entrySet()) {
                orderWeekCount += entry.getValue().size();
                if (orderWeekTopIndex > 10) {
                    continue;
                }
                try {
                    ServiceDO service = serviceDAO.getServiceById(entry.getKey());
                    if (service == null) {
                        log.warn("[orderStatistics][{}] TOP10输出跳过serviceId={}：服务不存在",
                                taskId, entry.getKey());
                        continue;
                    }
                    orderWeekTopStr.append("\n").append(orderWeekTopIndex++).append(".")
                            .append(service.getName()).append("-").append(service.getCode()).append(":")
                            .append(entry.getValue().size()).append("个");
                } catch (Exception e) {
                    log.error("[orderStatistics][{}] TOP10输出失败，已跳过：serviceId={}",
                            taskId, entry.getKey(), e);
                }
            }
            log.info("[orderStatistics][{}] 服务TOP10统计完成，共{}个分类，订单总数={}",
                    taskId, sortedByListSize.size(), orderWeekCount);

            String orderWeekCountStr = "上周新增签证总量：" + orderWeekCount;
            String message = orderWeekCountStr + "\n\n" + orderWeekTopStr + "\n\n"
                    + careerAssessmentWeekStr + "\n" + eoiWeekStr;
            log.info("[orderStatistics][{}] 最终统计结果：\n{}", taskId, message);

            if (!"test".equalsIgnoreCase(currentEnvironment)) {
                boolean sendSuccess = WXWorkAPI.sendWecomRotMsg(message);
                if (sendSuccess) {
                    log.info("[orderStatistics][{}] 企业微信消息发送成功", taskId);
                } else {
                    log.error("[orderStatistics][{}] 企业微信消息发送失败，sendWecomRotMsg返回false", taskId);
                }
            } else {
                log.info("[orderStatistics][{}] 当前为test环境，跳过企业微信发送", taskId);
            }
        } catch (Exception e) {
            log.error("[orderStatistics][{}] 任务执行失败", taskId, e);
        } finally {
            log.info("[orderStatistics][{}] 任务结束，总耗时={}ms",
                    taskId, System.currentTimeMillis() - startMillis);
        }
    }

    // 半个小时执行一次
//    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0/30 * * * ?")
//    public void externalContactImport() {
//        executor.execute(() -> {
//            try {
//                // 获取当前时间
//                LocalDateTime now = LocalDateTime.now();
//
//                // 将LocalDateTime转换为Instant以获取时间戳（毫秒）
//                Instant currentInstant = now.atZone(ZoneId.systemDefault()).toInstant();
////        long currentTimestampMillis = currentInstant.toEpochMilli();
//                long lastDayTimestamp = currentInstant.getEpochSecond(); // 如果你需要秒为单位的时间戳
//
//                // 计算前半个小时的时间
//                LocalDateTime halfHourAgo = now.minus(30, ChronoUnit.MINUTES);
//
//                // 将前半个小时的LocalDateTime转换为Instant以获取时间戳（毫秒）
//                Instant halfHourAgoInstant = halfHourAgo.atZone(ZoneId.systemDefault()).toInstant();
////        long halfHourAgoTimestampMillis = halfHourAgoInstant.toEpochMilli();
//                long firstDayTimestamp = halfHourAgoInstant.getEpochSecond(); // 如果你需要秒为单位的时间戳
//
//
//                List<AdviserDO> adviserDOS = adviserDAO.listAdviser(null, null, 0, 10000);
//                List<AdviserDO> newAdviserDOs = new ArrayList<>();
//                for (AdviserDO a : adviserDOS) {
//                    AdminUserDO userDO = adminUserDAO.getUserByAdviserId(a.getId(), null);
//                    if (ObjectUtil.isNotNull(userDO) && StringUtil.isNotEmpty(userDO.getOperUserId()) && "ENABLED".equals(a.getState())) {
//                        a.setOperUserId(userDO.getOperUserId());
//                        newAdviserDOs.add(a);
//                    }
//                }
//                Map<Integer, String> collect = newAdviserDOs.stream().collect(Collectors.toMap(AdviserDO::getId, AdviserDO::getOperUserId));
//                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US); // HH表示24小时制
//                // 获取token
//                String urlToken = "https://open.weibanzhushou.com/open-api/access_token/get";
//                HashMap<String, String> uriVariablesMap = new HashMap<>();
//                uriVariablesMap.put("corp_id", weibanCropId);
//                uriVariablesMap.put("secret", weibanSecret);
//                log.info("uriVariablesMap : " + uriVariablesMap);
//                JSONObject weibanTokenJsonObject = restTemplate.postForObject(urlToken, uriVariablesMap, JSONObject.class);
//                if ((int) weibanTokenJsonObject.get("errcode") != 0) {
//                    ServiceException se = new ServiceException(weibanTokenJsonObject.get("errmsg").toString());
//                    se.setCode(ErrorCodeEnum.OTHER_ERROR.code());
//                }
//                log.info(weibanTokenJsonObject.get("access_token").toString());
//                AtomicInteger length = new AtomicInteger(0);
//                JSONArray jsonArray = new JSONArray();
//                Map<Integer, JSONArray> jsonArrayHashMap = new HashMap<>();
////        for (AdviserDO e : newAdviserDOs) {
//                for (AdviserDO e : newAdviserDOs) {
//                    // 获取列表
//                    String url = StringUtil.merge("https://open.weibanzhushou.com/open-api/external_user/list?",
//                            "access_token={accessToken}", "&staff_id={staffId}", "&limit={limit}&offset={offset}",
//                            "&start_time={startTime}&end_time={endTime}");
//                    HashMap<String, Object> paramMap = new HashMap<>();
//                    Integer offset = 0;
//                    paramMap.put("accessToken", weibanTokenJsonObject.get("access_token").toString());
//                    paramMap.put("limit", 100);
//                    paramMap.put("offset", offset);
//                    paramMap.put("staffId", e.getOperUserId());
////            paramMap.put("staffId", "ZhiNanZhenemily");
//                    paramMap.put("startTime", firstDayTimestamp);
//                    paramMap.put("endTime", lastDayTimestamp);
////            log.info("URL : " + url);
////            log.info("Params : " + paramMap);
//                    JSONObject weibanUserListJsonObject = restTemplate.getForObject(url, JSONObject.class, paramMap);
//                    if (ObjectUtil.isNull(weibanUserListJsonObject)) {
//                        log.warn("'weibanUserListJsonObject' not exist !");
//                        return;
//                    }
////            log.info("weibanUserListJsonObject : " + weibanUserListJsonObject.toString());
//                    if ((int) weibanUserListJsonObject.get("errcode") != 0) {
//                        log.warn("调用微伴API异常!");
//                        return;
//                    }
//                    if (!weibanUserListJsonObject.containsKey("external_user_list")) {
//                        log.warn("'external_user_list' not exist by Json !");
//                        return;
//                    }
//                    // 获取列表数据
////            jsonArray = weibanUserListJsonObject.getJSONArray("external_user_list");
////            if (ObjectUtil.isNull(jsonArray)) {
////                log.warn("'jsonArray' is null : " + weibanUserListJsonObject.toString());
////                return;
////            }
//                    Integer total = (Integer) weibanUserListJsonObject.get("total");
//                    length.getAndAdd(total);
//                    for (int i = 0; i < total; i = i + 100) {
//                        paramMap.put("accessToken", weibanTokenJsonObject.get("access_token").toString());
//                        paramMap.put("limit", 100);
//                        paramMap.put("offset", i);
//                        paramMap.put("staffId", e.getOperUserId());
////            paramMap.put("staffId", "ZhiNanZhenemily");
//                        paramMap.put("startTime", firstDayTimestamp);
//                        paramMap.put("endTime", lastDayTimestamp);
////                log.info("URL : " + url);
////                log.info("Params : " + paramMap);
//                        JSONObject weibanUserListJsonObjectTmp = restTemplate.getForObject(url, JSONObject.class, paramMap);
//                        if (ObjectUtil.isNull(weibanUserListJsonObjectTmp)) {
//                            log.warn("'weibanUserListJsonObject' not exist !");
//                            return;
//                        }
//                        log.info("weibanUserListJsonObject : " + weibanUserListJsonObjectTmp.toString());
//                        if ((int) weibanUserListJsonObjectTmp.get("errcode") != 0) {
//                            log.warn("调用微伴API异常!");
//                            return;
//                        }
//                        if (!weibanUserListJsonObjectTmp.containsKey("external_user_list")) {
//                            log.warn("'external_user_list' not exist by Json !");
//                            return;
//                        }
//                        // 获取列表数据
//                        JSONArray jsonArray2 = weibanUserListJsonObjectTmp.getJSONArray("external_user_list");
//                        if (ObjectUtil.isNull(jsonArray2)) {
//                            log.warn("'jsonArray' is null : " + weibanUserListJsonObjectTmp.toString());
//                            return;
//                        }
//                        jsonArray.addAll(jsonArray2);
//                        if (jsonArrayHashMap.get(e.getId()) == null) {
//                            jsonArrayHashMap.put(e.getId(), jsonArray2);
//                        } else {
//                            JSONArray objects = jsonArrayHashMap.get(e.getId());
//                            objects.addAll(jsonArray2);
//                            jsonArrayHashMap.put(e.getId(), objects);
//                        }
//
//                    }
//                }
//                List<QywxExternalUserDTO> qywxExternalUserDTOS = new ArrayList<>();
//                jsonArrayHashMap.forEach((k, v) -> {
//                    List<WeBanUserDTO> weBanUserDTOS = JSONArray.parseArray(v.toJSONString(), WeBanUserDTO.class);
//                    try {
//                        for (WeBanUserDTO weBanUserDTO : weBanUserDTOS) {
//                            String externalUserid = weBanUserDTO.getId();
//                            QywxExternalUserDTO qywxExternalUserDto = new QywxExternalUserDTO();
//                            // createtime
//                            if (weBanUserDTO.getCreatedAt() != null)
//                                qywxExternalUserDto.setCreateTime(
//                                        new Date(Long.parseLong(String.valueOf(weBanUserDTO.getCreatedAt())) * 1000));
//                            // adviserId
//                            qywxExternalUserDto.setAdviserId(k);
//                            // externalUserid
//                            qywxExternalUserDto.setExternalUserid(externalUserid);
//                            // name
//                            if (weBanUserDTO.getName() != null) {
//                                String s = new String(weBanUserDTO.getName().getBytes(), StandardCharsets.UTF_8);
//                                qywxExternalUserDto.setName(s);
//                            }
//
//                            // type
//                            if (weBanUserDTO.getType() != null)
//                                qywxExternalUserDto.setType(weBanUserDTO.getType());
//                            // avatar
//                            if (weBanUserDTO.getAvatar() != null)
//                                qywxExternalUserDto.setAvatar(weBanUserDTO.getAvatar());
//                            // gender
//                            if (weBanUserDTO.getGender() != null)
//                                qywxExternalUserDto.setGender(weBanUserDTO.getGender());
//                            // unionid
//                            if (weBanUserDTO.getUnionid() != null)
//                                qywxExternalUserDto.setUnionId(weBanUserDTO.getUnionid());
//                            // state
//                            qywxExternalUserDto.setState("WCZ");
//                            qywxExternalUserDTOS.add(qywxExternalUserDto);
//                        }
//                    } catch (Exception x) {
//                        x.printStackTrace();
//                    }
//                });
//                Map<String, QywxExternalUserDTO> qywxExternalUserDTOMap = qywxExternalUserDTOS.stream().collect(Collectors.toMap(QywxExternalUserDTO::getExternalUserid, Function.identity(), (v1, v2) -> v2));
//                List<String> userExternalUserids = qywxExternalUserDTOS.stream().map(QywxExternalUserDTO::getExternalUserid).collect(Collectors.toList());
//                List<List<String>> result = new ArrayList<>();
//                int currentIndex = 0;
//                while (currentIndex < userExternalUserids.size()) {
//                    int endIndex = Math.min(currentIndex + 20, userExternalUserids.size());
//                    List<String> subList = userExternalUserids.subList(currentIndex, endIndex);
//                    result.add(new ArrayList<>(subList)); // 创建一个新的ArrayList来避免对原始列表的修改影响子列表
//                    currentIndex += 20;
//                }
//                // 客户详情
//                String urlDetail = StringUtil.merge("https://open.weibanzhushou.com/open-api/external_user/batch_get?",
//                        "access_token={accessToken}");
//                HashMap<String, Object> paramMapDetail = new HashMap<>();
//                for (List<String> a : result) {
//                    // 顾问id
//                    paramMapDetail.put("accessToken", weibanTokenJsonObject.get("access_token").toString());
////            JSONObject weibanUserDetailJsonObject = restTemplate.getForObject(urlDetail, JSONObject.class, paramMapDetail);
//                    JSONObject jsonObject = new JSONObject();
//                    List<String> objects = new ArrayList<>();
//                    log.info("当前请求用户组--------------------------" + a);
//                    objects.addAll(a);
//                    jsonObject.put("id_list", objects);
//                    JSONObject weibanUserDetailJsonObject = restTemplate.postForObject(urlDetail, jsonObject, JSONObject.class, paramMapDetail);
//                    if ((Integer)weibanUserDetailJsonObject.get("errcode") == 0) {
//                        List<WeBanUserDTO> weBanUserDTOS = JSONArray.parseArray(weibanUserDetailJsonObject.getJSONArray("external_user").toJSONString(), WeBanUserDTO.class);
//                        Map<String, List<FollowStaffsDTO>> followStaffsDTOs = weBanUserDTOS.stream().collect(Collectors.toMap(WeBanUserDTO::getId, WeBanUserDTO::getFollowStaffs));
//                        followStaffsDTOs.forEach((k, v) -> {
//                            QywxExternalUserDTO qywxExternalUserDTO = qywxExternalUserDTOMap.get(k);
//                            List<FollowStaffsDTO> collect1 = v.stream().filter(FollowStaffsDTO -> collect.get(qywxExternalUserDTO.getAdviserId()).equals(FollowStaffsDTO.getStaffId())).collect(Collectors.toList());
//                            if (!collect1.isEmpty()) {
//                                FollowStaffsDTO followStaffsDTO = collect1.get(0);
//                                String jsonString = JSONObject.toJSONString(followStaffsDTO.getTags());
//                                qywxExternalUserDTO.setTagsDTOS(followStaffsDTO.getTags());
//                                qywxExternalUserDTO.setTags(jsonString);
//                                qywxExternalUserDTO.setStateText(followStaffsDTO.getStateText());
//                            }
//                            qywxExternalUserDTOMap.put(k, qywxExternalUserDTO);
//                        });
//                    }
//                }
//                List<QywxExternalUserDTO> collect1 = qywxExternalUserDTOMap.values().stream().collect(Collectors.toList());
//                List<QywxExternalUserDTO> qywxExternalUserDTOS1 = new ArrayList<>();
//                collect1.forEach(e -> {
//                    QywxExternalUserDO byExternalUserid = qywxExternalUserDAO.getByExternalUserid(e.getExternalUserid());
//                    if (ObjectUtil.isNull(byExternalUserid)) {
//                        qywxExternalUserDTOS1.add(e);
//                    }
//                });
//                if (!qywxExternalUserDTOS1.isEmpty()) {
//                    qywxExternalUserDAO.bacthAdd(qywxExternalUserDTOS1);
//                }
//                log.info("当前请求开始时间为----------" + firstDayTimestamp + "当前请求结束时间为-----------" + lastDayTimestamp);
//                log.info("总数量为-------------------------" + length.get());
//            } catch (Exception e) {
//                e.printStackTrace();
//            }
//        });
//    }

    private static VisaOfficialDO buildVisaOfficialDo(ServiceOrderDO e) {
        VisaOfficialDO visaDto = new VisaOfficialDO();
        visaDto.setState(BaseCommissionOrderController.ReviewKjStateEnum.PENDING.toString());
        visaDto.setUserId(e.getUserId());
        visaDto.setCode(UUID.randomUUID().toString());
        visaDto.setHandlingDate(new Date());
        visaDto.setReceiveTypeId(e.getReceiveTypeId());
        visaDto.setReceiveDate(e.getReceiveDate());
        visaDto.setServiceId(e.getServiceId());
        visaDto.setServiceOrderId(e.getId());
        visaDto.setInstallment(e.getInstallment());
        visaDto.setPaymentVoucherImageUrl1(e.getPaymentVoucherImageUrl1());
        visaDto.setPaymentVoucherImageUrl2(e.getPaymentVoucherImageUrl2());
        visaDto.setPaymentVoucherImageUrl3(e.getPaymentVoucherImageUrl3());
        visaDto.setPaymentVoucherImageUrl4(e.getPaymentVoucherImageUrl4());
        visaDto.setPaymentVoucherImageUrl5(e.getPaymentVoucherImageUrl5());
        visaDto.setVisaVoucherImageUrl(e.getVisaVoucherImageUrl());
        visaDto.setPerAmount(e.getPerAmount());
        visaDto.setAmount(e.getAmount());
        if (visaDto.getPerAmount() < visaDto.getAmount()) {
            log.info("本次应收款(" + visaDto.getPerAmount() + ")不能小于本次已收款(" + visaDto.getAmount() + ")!");
        }
        visaDto.setCurrency(e.getCurrency());
        visaDto.setExchangeRate(e.getExchangeRate());
        visaDto.setDiscount(visaDto.getPerAmount() - visaDto.getAmount());
        visaDto.setAdviserId(e.getAdviserId());
        visaDto.setMaraId(e.getMaraId());
        visaDto.setOfficialId(e.getOfficialId());
        visaDto.setRemarks(e.getRemarks());
        double commission = visaDto.getAmount();
        if ("CNY".equals(e.getCurrency())) {
            BigDecimal bigDecimal = BigDecimal.valueOf(commission);
            BigDecimal bigDecimalExc = BigDecimal.valueOf(e.getExchangeRate());
            BigDecimal divide = bigDecimal.divide(bigDecimalExc, 4, RoundingMode.HALF_UP);
            commission = divide.doubleValue();
        }
        visaDto.setGst(commission / 11);
        visaDto.setDeductGst(commission - visaDto.getGst());
        visaDto.setBonus(visaDto.getDeductGst() * 0.1);
        visaDto.setExpectAmount(commission);

        double _perAmount = 0.00;
        double _amount = 0.00;
        visaDto.setState(BaseCommissionOrderController.ReviewKjStateEnum.REVIEW.toString()); // 第一笔单子直接进入财务审核状态
        visaDto.setKjApprovalDate(new Date());
        return visaDto;
    }

}
