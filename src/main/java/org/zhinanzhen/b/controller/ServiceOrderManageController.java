package org.zhinanzhen.b.controller;

import com.alibaba.excel.EasyExcel;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.serializer.SerializerFeature;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikasoa.core.ErrorCodeEnum;
import com.ikasoa.core.utils.ListUtil;
import com.ikasoa.core.utils.ObjectUtil;
import com.ikasoa.core.utils.StringUtil;
import com.ikasoa.web.workflow.Context;
import com.ikasoa.web.workflow.Node;
import com.ikasoa.web.workflow.Workflow;
import com.ikasoa.web.workflow.WorkflowStarter;
import com.ikasoa.web.workflow.impl.WorkflowStarterImpl;
import jxl.Workbook;
import jxl.WorkbookSettings;
import jxl.format.Alignment;
import jxl.format.Colour;
import jxl.format.VerticalAlignment;
import jxl.write.Label;
import jxl.write.WritableCellFormat;
import jxl.write.WritableSheet;
import jxl.write.WriteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.zhinanzhen.b.controller.nodes.SONodeFactory;
import org.zhinanzhen.b.dao.InsuranceCompanyDAO;
import org.zhinanzhen.b.dao.MaraDAO;
import org.zhinanzhen.b.dao.ServiceDAO;
import org.zhinanzhen.b.dao.ServiceAssessDao;
import org.zhinanzhen.b.dao.ServiceOrderDAO;
import org.zhinanzhen.b.dao.ContractPdfAnalysisCacheDAO;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.*;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.b.service.pojo.ant.Sorter;
import org.zhinanzhen.tb.controller.BaseController;
import org.zhinanzhen.tb.controller.ListResponse;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.dao.AdviserDAO;
import org.zhinanzhen.tb.dao.AdminUserDAO;
import org.zhinanzhen.tb.dao.UserDAO;
import org.zhinanzhen.tb.dao.pojo.AdviserDO;
import org.zhinanzhen.tb.dao.pojo.AdminUserDO;
import org.zhinanzhen.tb.service.RegionService;
import org.zhinanzhen.tb.service.ServiceException;
import org.zhinanzhen.tb.service.UserService;
import org.zhinanzhen.tb.service.pojo.AdviserDTO;
import org.zhinanzhen.tb.service.pojo.RegionDTO;
import org.zhinanzhen.tb.utils.SendEmailUtil;
import org.zhinanzhen.tb.utils.ServiceOrderTokenAuth;
import org.zhinanzhen.tb.utils.WXWorkAPI;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Controller
@CrossOrigin(origins = "*", maxAge = 3600)
@RequestMapping("/serviceOrderManage")
@Slf4j
public class ServiceOrderManageController extends BaseController {

    @Resource
    private org.zhinanzhen.b.service.impl.ServiceOrderOfferRecognitionService serviceOrderOfferRecognitionService;

    private static final Logger LOG = LoggerFactory.getLogger(ServiceOrderManageController.class);
    private static final int TOKEN_ADVISER_ID = ServiceOrderTokenAuth.ADVISER_ID;

    private static final String CONTRACT_UPLOAD_DIR = "/uploads/contract_data_image_url_s3/";
    private static final long MAX_CONTRACT_PDF_SIZE = 20L * 1024L * 1024L;
    private static final Pattern SERVICE_CODE_PATTERN = Pattern.compile("\\d+");
    private static final String PDF_ANALYSIS_PROCESSING = "PROCESSING";
    private static final String PDF_ANALYSIS_SUCCESS = "SUCCESS";
    private static final String PDF_ANALYSIS_FAILED = "FAILED";
    private static final String CONTRACT_PDF_ANALYSIS_SOURCE =
            "org.zhinanzhen.b.controller.ServiceOrderManageController#addServiceOrder";

    private static WorkflowStarter workflowStarter = new WorkflowStarterImpl();

    @Resource
    ServiceOrderService serviceOrderService;    

    @Resource
    private org.zhinanzhen.b.service.impl.MultiRoleServiceOrderFlow multiRoleServiceOrderFlow;

    @Resource
    VisaService visaService;

    @Resource
    ApplicantService applicantService;

    @Resource
    ServiceOrderApplicantService serviceOrderApplicantService;

    @Resource
    UserService userService;

    @Resource
    ServicePackageService servicePackageService;

    @Resource
    RegionService regionService;

    @Resource
    ServiceAssessService serviceAssessService;

    @Resource
    CommissionOrderService commissionOrderService;

    @Resource
    ServiceOrderReadcommittedDateService serviceOrderReadcommittedDateService;

    @Resource
    SONodeFactory soNodeFactory;

    @Resource
    WXWorkService wxWorkService;

    @Resource
    VisaOfficialController visaOfficialController;

    @Resource
    VisaOfficialService visaOfficialService;

    @Resource
    private ServiceService serviceService;

    @Resource
    private ServicePackagePriceService servicePackagePriceService;

    @Resource
    private InsuranceCompanyDAO insuranceCompanyDAO;

    @Resource
    private CloudDiskService cloudDiskService;

    @Resource
    private OfficialService officialService;

    private SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    @Autowired
    private ServiceOrderDAO serviceOrderDAO;
    @Autowired
    private UserDAO userDAO;
    @Autowired
    private AdviserDAO adviserDAO;
    @Resource
    private AdminUserDAO adminUserDAO;
    @Autowired
    private MaraDAO maraDAO;
    @Autowired
    private ServiceDAO serviceDAO;
    @Autowired
    private ServiceAssessDao serviceAssessDao;
    @Autowired
    private ServiceOrderManageService serviceOrderManageService;

    @Resource
    private ChartForAI chartForAI;

    @Resource
    private ContractPdfAnalysisCacheDAO contractPdfAnalysisCacheDAO;

    @Value("${deepseek.APIKEY}")
    private String DEEPSEEK_API_KEY;

    public enum ReviewAdviserStateEnum {
        PENDING, REVIEW, APPLY, COMPLETE, PAID, CLOSE;

        public static ReviewAdviserStateEnum get(String name) {
            for (ReviewAdviserStateEnum e : ReviewAdviserStateEnum.values())
                if (e.toString().equals(name))
                    return e;
            return null;
        }
    }

    public enum ReviewMaraStateEnum {
        WAIT, REVIEW, FINISH;

        public static ReviewMaraStateEnum get(String name) {
            for (ReviewMaraStateEnum e : ReviewMaraStateEnum.values())
                if (e.toString().equals(name))
                    return e;
            return null;
        }
    }

    public enum ReviewOfficialStateEnum {
        PENDING, WAIT, REVIEW, FINISH, APPLY, COMPLETE, PAID, CLOSE;

        public static ReviewOfficialStateEnum get(String name) {
            for (ReviewOfficialStateEnum e : ReviewOfficialStateEnum.values())
                if (e.toString().equals(name))
                    return e;
            return null;
        }
    }

    public enum ServiceOrderReviewStateEnum {
        ADVISER, OFFICIAL, MARA, KJ;

        public static ServiceOrderReviewStateEnum get(String name) {
            for (ServiceOrderReviewStateEnum e : ServiceOrderReviewStateEnum.values())
                if (e.toString().equals(name))
                    return e;
            return null;
        }
    }

    public enum ServiceOrderTypeEnum {
        OVST("留学"), VISA("签证"), SIV("独立技术移民"), NSV("雇主担保"), ZX("咨询");

        private String meaning;

        ServiceOrderTypeEnum(String meaning) {
            this.meaning = meaning;
        }

        public static ServiceOrderTypeEnum get(String name) {
            for (ServiceOrderTypeEnum e : ServiceOrderTypeEnum.values())
                if (e.toString().equals(name))
                    return e;
            return null;
        }
    }

    @RequestMapping(value = "/upload_img", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> uploadImage(@RequestParam MultipartFile file, HttpServletRequest request,
                                        HttpServletResponse response) throws IllegalStateException, IOException {
        super.setPostHeader(response);
        return super.upload2(file, request.getSession(), "/uploads/payment_voucher_image_url_s3/");
    }

    @RequestMapping(value = "/upload_visa_voucher_img", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> uploadVisaVoucherImage(@RequestParam MultipartFile file, HttpServletRequest request,
                                                   HttpServletResponse response) throws IllegalStateException, IOException {
        super.setPostHeader(response);
        return super.upload2(file, request.getSession(), "/uploads/visa_voucher_image_url/");
    }

    @RequestMapping(value = "/upload_invoice_voucher_img", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> uploadInvoiceVoucherImage(@RequestParam MultipartFile file, HttpServletRequest request,
                                                      HttpServletResponse response) throws IllegalStateException, IOException {
        super.setPostHeader(response);
        return super.upload2(file, request.getSession(), "/uploads/invoice_voucher_image_url/");
    }

    @RequestMapping(value = "/upload_low_price_img", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> uploadLowPriceImage(@RequestParam MultipartFile file, HttpServletRequest request,
                                                HttpServletResponse response) throws IllegalStateException, IOException {
        super.setPostHeader(response);
        return super.upload2(file, request.getSession(), "/uploads/low_price_image_url/");
    }

    @RequestMapping(value = "/delete_visa_voucher_img", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> deleteVisaVoucherImg(@RequestParam(value = "offerUrl") String url, HttpServletRequest request,
                                                HttpServletResponse response) throws IllegalStateException, IOException {
        super.setPostHeader(response);
        return super.deleteFile(url);
    }

    @RequestMapping(value = "/add", method = RequestMethod.POST)
    @ResponseBody
    @Transactional(rollbackFor = Exception.class)
    public Response<Integer> addServiceOrder(
                                             @RequestParam(value = "isPay", required = false) String isPay,
                                             @RequestParam(value = "receiveTypeId", required = false) String receiveTypeId,
                                             @RequestParam(value = "receiveDate", required = false) String receiveDate,
                                             @RequestParam(value = "receivable", required = false) String receivable,
                                             @RequestParam(value = "discount", required = false) String discount,
                                             @RequestParam(value = "received", required = false) String received,
                                             @RequestParam(value = "installment", required = false) Integer installment,
                                             @RequestParam(value = "paymentVoucherImageUrl1", required = false) String paymentVoucherImageUrl1,
                                             @RequestParam(value = "paymentVoucherImageUrl2", required = false) String paymentVoucherImageUrl2,
                                             @RequestParam(value = "paymentVoucherImageUrl3", required = false) String paymentVoucherImageUrl3,
                                             @RequestParam(value = "paymentVoucherImageUrl4", required = false) String paymentVoucherImageUrl4,
                                             @RequestParam(value = "paymentVoucherImageUrl5", required = false) String paymentVoucherImageUrl5,
                                             @RequestParam(value = "lowPriceImageUrl", required = false) String lowPriceImageUrl,
                                             @RequestParam(value = "perAmount", required = false) String perAmount,
                                             @RequestParam(value = "amount", required = false) String amount,
                                             @RequestParam(value = "expectAmount", required = false) String expectAmount,
                                             @RequestParam(value = "exchangeRate", required = false) String exchangeRate,
                                             @RequestParam(value = "currency", required = false) String currency,
                                             @RequestParam(value = "gst", required = false) String gst,
                                             @RequestParam(value = "type", required = false) String type,
                                             @RequestParam(value = "deductGst", required = false) String deductGst,
                                             @RequestParam(value = "bonus", required = false) String bonus,
                                             @RequestParam(value = "remarks", required = false) String remarks,
                                             @RequestParam(value = "closedReason", required = false) String closedReason,
                                             @RequestParam(value = "isHistory", required = false) String isHistory,
                                             @RequestParam(value = "verifyCode", required = false) String verifyCode,
                                             @RequestParam(value = "refNo", required = false) String refNo,
                                             @RequestParam(value = "officialData", required = false) String officialData,
                                             @RequestParam(value = "adviserId", required = false) String adviserId,
                                             @RequestParam(value = "userId", required = false) String userId,
                                             @RequestParam(value = "maraId", required = false) String maraId,
                                             @RequestParam(value = "serviceOrderJson", required = false) String serviceOrderJsons,
                                             @RequestParam(value = "contractData", required = false) String contractData,
                                             HttpServletRequest request, HttpServletResponse response) throws ServiceException {
        super.setPostHeader(response);
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        boolean primaryAdviser = adminUserLoginInfo != null
                && ("SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                || "GW".equalsIgnoreCase(adminUserLoginInfo.getApList()));
        Integer linkedAdviserId = adminUserLoginInfo == null || primaryAdviser ? null
                : multiRoleServiceOrderFlow.adviserIdOf(adminUserLoginInfo.getId());
        if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                && !"GW".equalsIgnoreCase(adminUserLoginInfo.getApList()) && linkedAdviserId == null)) {
            return new Response<Integer>(1, "仅限顾问和超级管理员能创建服务订单.", 0);
        }
        if (linkedAdviserId != null && !"GW".equalsIgnoreCase(adminUserLoginInfo.getApList())
                && !"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList()))
            adviserId = linkedAdviserId.toString();
        return createServiceOrder(adminUserLoginInfo, adviserId,
                isPay, receiveTypeId, receiveDate, receivable, discount, received, installment,
                paymentVoucherImageUrl1, paymentVoucherImageUrl2, paymentVoucherImageUrl3,
                paymentVoucherImageUrl4, paymentVoucherImageUrl5, lowPriceImageUrl, perAmount, amount,
                expectAmount, exchangeRate, currency, gst, type, deductGst, bonus, remarks, closedReason,
                isHistory, verifyCode, refNo, userId, maraId, serviceOrderJsons, contractData, request);
    }

    @RequestMapping(value = "/addByToken", method = RequestMethod.POST)
    @ResponseBody
    @Transactional(rollbackFor = Exception.class)
    public Response<Integer> addServiceOrderByToken(
            @RequestParam(value = "token", required = false) String token,
            @RequestParam(value = "isPay", required = false) String isPay,
            @RequestParam(value = "receiveTypeId", required = false) String receiveTypeId,
            @RequestParam(value = "receiveDate", required = false) String receiveDate,
            @RequestParam(value = "receivable", required = false) String receivable,
            @RequestParam(value = "discount", required = false) String discount,
            @RequestParam(value = "received", required = false) String received,
            @RequestParam(value = "installment", required = false) Integer installment,
            @RequestParam(value = "paymentVoucherImageUrl1", required = false) String paymentVoucherImageUrl1,
            @RequestParam(value = "paymentVoucherImageUrl2", required = false) String paymentVoucherImageUrl2,
            @RequestParam(value = "paymentVoucherImageUrl3", required = false) String paymentVoucherImageUrl3,
            @RequestParam(value = "paymentVoucherImageUrl4", required = false) String paymentVoucherImageUrl4,
            @RequestParam(value = "paymentVoucherImageUrl5", required = false) String paymentVoucherImageUrl5,
            @RequestParam(value = "lowPriceImageUrl", required = false) String lowPriceImageUrl,
            @RequestParam(value = "perAmount", required = false) String perAmount,
            @RequestParam(value = "amount", required = false) String amount,
            @RequestParam(value = "expectAmount", required = false) String expectAmount,
            @RequestParam(value = "exchangeRate", required = false) String exchangeRate,
            @RequestParam(value = "currency", required = false) String currency,
            @RequestParam(value = "gst", required = false) String gst,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "deductGst", required = false) String deductGst,
            @RequestParam(value = "bonus", required = false) String bonus,
            @RequestParam(value = "remarks", required = false) String remarks,
            @RequestParam(value = "closedReason", required = false) String closedReason,
            @RequestParam(value = "isHistory", required = false) String isHistory,
            @RequestParam(value = "verifyCode", required = false) String verifyCode,
            @RequestParam(value = "refNo", required = false) String refNo,
            @RequestParam(value = "officialData", required = false) String officialData,
            @RequestParam(value = "adviserId", required = false) String ignoredAdviserId,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "maraId", required = false) String maraId,
            @RequestParam(value = "serviceOrderJson", required = false) String serviceOrderJsons,
            @RequestParam(value = "contractData", required = false) String contractData,
            HttpServletRequest request, HttpServletResponse response) throws ServiceException {
        super.setPostHeader(response);
        if (StringUtils.isBlank(token))
            return new Response<>(1, "token不能为空。", 0);
        if (!ServiceOrderController.isValidServiceOrderToken(token))
            return new Response<>(1, "token无效，无权创建订单。", 0);

        AdminUserDO account = adminUserDAO.getAdminUserByAdviserId(TOKEN_ADVISER_ID);
        if (account == null || "DISABLED".equalsIgnoreCase(account.getStatus()))
            return new Response<>(1, "固定顾问未关联可用的后台账号，无法创建订单。", 0);
        // 审批和合同校验使用后台账号 ID，订单归属使用顾问 ID。
        AdminUserLoginInfo operator = new AdminUserLoginInfo();
        operator.setId(account.getId());
        operator.setAdviserId(TOKEN_ADVISER_ID);
        operator.setApList("GW");
        return createServiceOrder(operator, String.valueOf(TOKEN_ADVISER_ID),
                isPay, receiveTypeId, receiveDate, receivable, discount, received, installment,
                paymentVoucherImageUrl1, paymentVoucherImageUrl2, paymentVoucherImageUrl3,
                paymentVoucherImageUrl4, paymentVoucherImageUrl5, lowPriceImageUrl, perAmount, amount,
                expectAmount, exchangeRate, currency, gst, type, deductGst, bonus, remarks, closedReason,
                isHistory, verifyCode, refNo, userId, maraId, serviceOrderJsons, contractData, request);
    }

    private Response<Integer> createServiceOrder(AdminUserLoginInfo adminUserLoginInfo, String adviserId,
            String isPay, String receiveTypeId, String receiveDate, String receivable, String discount,
            String received, Integer installment, String paymentVoucherImageUrl1,
            String paymentVoucherImageUrl2, String paymentVoucherImageUrl3, String paymentVoucherImageUrl4,
            String paymentVoucherImageUrl5, String lowPriceImageUrl, String perAmount, String amount,
            String expectAmount, String exchangeRate, String currency, String gst, String type,
            String deductGst, String bonus, String remarks, String closedReason, String isHistory,
            String verifyCode, String refNo, String userId, String maraId, String serviceOrderJsons,
            String contractData, HttpServletRequest request) throws ServiceException {
        List<ServiceOrderJsonRequest> serviceOrderJson = new ArrayList<>();
        try {
            ObjectMapper objectMapper = new ObjectMapper();
            objectMapper.findAndRegisterModules();
            // 配置忽略未知属性
            objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            serviceOrderJson = objectMapper.readValue(
                    serviceOrderJsons,
                    new TypeReference<List<ServiceOrderJsonRequest>>() {}
            );
        } catch (JsonMappingException e) {
            throw new RuntimeException(e);
        } catch (JsonParseException e) {
            throw new RuntimeException(e);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        if (serviceOrderJson.isEmpty()) {
            return new Response<Integer>(1, "服务项目未选定，请选定服务", 0);
        }
        if (StringUtil.isNotEmpty(adviserId)) {
            int orderAdviserId = StringUtil.toInt(adviserId);
            boolean sameRecommendAdviser = serviceOrderJson.stream().anyMatch(order ->
                    order.getRecommendAdviserId() != null
                            && order.getRecommendAdviserId() > 0
                            && order.getRecommendAdviserId() == orderAdviserId);
            if (sameRecommendAdviser) {
                return new Response<Integer>(1, "推荐顾问不能与订单顾问相同，请重新选择。", 0);
            }
        }
        ServiceOrderDTO serviceOrderDto = new ServiceOrderDTO();
        serviceOrderDto.setCode(UUID.randomUUID().toString());
        serviceOrderDto.setState(ReviewAdviserStateEnum.PENDING.toString());
        serviceOrderDto.setPay("true".equalsIgnoreCase(isPay));
        if (StringUtil.isNotEmpty(receiveTypeId))
            serviceOrderDto.setReceiveTypeId(StringUtil.toInt(receiveTypeId));
        if (StringUtil.isNotEmpty(receiveDate))
            serviceOrderDto.setReceiveDate(new Date(Long.parseLong(receiveDate)));
        if (StringUtil.isNotEmpty(receivable))
            serviceOrderDto.setReceivable(Double.parseDouble(receivable));
        if (StringUtil.isNotEmpty(discount))
            serviceOrderDto.setDiscount(Double.parseDouble(discount));
        if (StringUtil.isNotEmpty(received))
            serviceOrderDto.setReceived(Double.parseDouble(received));
        if (installment != null && installment > 0)
            serviceOrderDto.setInstallment(installment);
        if (StringUtil.isNotEmpty(paymentVoucherImageUrl1))
            serviceOrderDto.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
        // else if (serviceOrderDto.isPay())
        // return new Response<Integer>(1, "必须上传支付凭证!", 0);
        if (StringUtil.isNotEmpty(paymentVoucherImageUrl2))
            serviceOrderDto.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
        if (StringUtil.isNotEmpty(paymentVoucherImageUrl3))
            serviceOrderDto.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
        if (StringUtil.isNotEmpty(paymentVoucherImageUrl4))
            serviceOrderDto.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
        if (StringUtil.isNotEmpty(paymentVoucherImageUrl5))
            serviceOrderDto.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
        if (StringUtil.isNotEmpty(lowPriceImageUrl))
            serviceOrderDto.setLowPriceImageUrl(lowPriceImageUrl);
        if (StringUtil.isNotEmpty(perAmount))
            serviceOrderDto.setPerAmount(Double.parseDouble(perAmount));
        if (StringUtil.isNotEmpty(amount))
            serviceOrderDto.setAmount(Double.parseDouble(amount));
        if (StringUtil.isNotEmpty(expectAmount))
            serviceOrderDto.setExpectAmount(Double.parseDouble(expectAmount));
        if (StringUtil.isNotEmpty(currency))
            serviceOrderDto.setCurrency(currency);
        if (StringUtil.isNotEmpty(exchangeRate))
            serviceOrderDto.setExchangeRate(Double.parseDouble(exchangeRate));
        if (StringUtil.isNotEmpty(gst))
            serviceOrderDto.setGst(Double.parseDouble(gst));
        if (StringUtil.isNotEmpty(deductGst))
            serviceOrderDto.setDeductGst(Double.parseDouble(deductGst));
        if (StringUtil.isNotEmpty(bonus))
            serviceOrderDto.setBonus(Double.parseDouble(bonus));
        if (StringUtil.isNotEmpty(remarks)) {
            serviceOrderDto.setRemarks(remarks);
        }
        if (StringUtil.isNotEmpty(type) && !"VISA".equalsIgnoreCase(type)) {
            serviceOrderDto.setType(type);
        }
        if (StringUtil.isNotEmpty(closedReason)) {
            serviceOrderDto.setClosedReason(closedReason);
        }
        serviceOrderDto.setHistory(isHistory != null && "true".equalsIgnoreCase(isHistory));
        if (isHistory != null && "true".equalsIgnoreCase(isHistory)) {
            serviceOrderDto.setRealPeopleNumber(0);
        }
        String cleanedVerifyCode = cleanVerifyCode(verifyCode);
        if (StringUtil.isNotEmpty(cleanedVerifyCode)) {
            serviceOrderDto.setVerifyCode(cleanedVerifyCode);
            serviceOrderDto.setRefNo(refNo);
        }
        if (StringUtil.isNotEmpty(adviserId)) {
            serviceOrderDto.setAdviserId(StringUtil.toInt(adviserId));
        }
        if (StringUtil.isNotEmpty(userId)) {
            serviceOrderDto.setUserId(StringUtil.toInt(userId));
        }
        if (StringUtil.isNotEmpty(maraId)) {
            serviceOrderDto.setMaraId(Integer.parseInt(maraId));
        }
        if (StringUtil.isNotEmpty(contractData)) {
            serviceOrderDto.setContractData(contractData);
        }
        // 子订单统一转换为外层（管理）订单的币种，通常是 AUD，并把收款金额按汇率同步换算。
        // 原先是直接报错“创建失败，请确认支付币种是否一致”，导致“子项按人民币收款、主单为澳币”的订单无法提交。
        String manageCurrency = StringUtil.isNotEmpty(serviceOrderDto.getCurrency()) ? serviceOrderDto.getCurrency() : "AUD";
        serviceOrderDto.setCurrency(manageCurrency);
        for (ServiceOrderJsonRequest serviceOrderJsonRequest : serviceOrderJson) {
            convertChildOrderCurrency(serviceOrderJsonRequest, manageCurrency, serviceOrderDto.getExchangeRate());
        }

        if (StringUtil.isNotEmpty(contractData)) {
            File contractPdfFile = null;
            AdviserDO validationAdviser = resolveValidationAdviser(adminUserLoginInfo);
            try {
                contractPdfFile = resolveContractPdf(contractData, request);
                log.debug("合同PDF完整路径: {}", contractPdfFile.getAbsolutePath());
                Response<JSONObject> analysisResponse = analyzeContractPdfWithCache(
                        contractPdfFile, contractData, adminUserLoginInfo.getId(), validationAdviser);
                if (analysisResponse == null || analysisResponse.getCode() != 0
                        || analysisResponse.getData() == null) {
                    String analysisMessage = analysisResponse == null
                            ? "未返回分析结果" : analysisResponse.getMessage();
                    log.warn("创建服务订单时合同PDF AI分析失败但已放行, contractData={}, message={}",
                            contractData, analysisMessage);
                } else {
                    String contractValidationError = validateContractPdf(
                            analysisResponse.getData(), serviceOrderDto, serviceOrderJson);
                    if (contractValidationError != null) {
                        String comparisonData = buildContractComparisonData(
                                analysisResponse.getData(), serviceOrderDto, serviceOrderJson);
                        recordContractValidationFailure(
                                contractPdfFile, contractData, contractValidationError, comparisonData,
                                validationAdviser);
                        log.warn("合同PDF校验未通过但已放行创建服务订单, contractData={}, validationResult={}",
                                contractData, contractValidationError);
                    }
                }
            } catch (Exception e) {
                String analysisError = buildContractAnalysisErrorMessage(e);
                log.warn("创建服务订单时合同PDF分析异常但已放行, contractData={}, message={}",
                        contractData, analysisError, e);
                recordContractAnalysisFailure(
                        contractPdfFile, contractData, analysisError,
                        adminUserLoginInfo, validationAdviser);
            }
        }

        int addResult = serviceOrderManageService.add(serviceOrderDto);
        if (addResult > 0) {
            if (serviceOrderJson != null && !serviceOrderJson.isEmpty()) {
                // 143和600组合金额分配
                boolean verifyCodeAssigned = false;
                for (ServiceOrderJsonRequest serviceOrderJsonRequest : serviceOrderJson) {
                    serviceOrderJsonRequest.setManageId(serviceOrderDto.getId());
                    serviceOrderJsonRequest.setAdviserId(adviserId);
                    serviceOrderJsonRequest.setReceiveTypeId(receiveTypeId);
                    serviceOrderJsonRequest.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
                    serviceOrderJsonRequest.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
                    serviceOrderJsonRequest.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
                    serviceOrderJsonRequest.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
                    serviceOrderJsonRequest.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
                    serviceOrderJsonRequest.setReceiveDate(receiveDate);
                    serviceOrderJsonRequest.setContractData(contractData);
                    if (!verifyCodeAssigned && StringUtil.isNotEmpty(cleanedVerifyCode)) {
                        serviceOrderJsonRequest.setVerifyCode(cleanedVerifyCode);
                        serviceOrderJsonRequest.setRefNo(refNo);
                        verifyCodeAssigned = true;
                    } else {
                        serviceOrderJsonRequest.setVerifyCode(null);
                        serviceOrderJsonRequest.setRefNo(null);
                    }
                    Response<Integer> childOrderResponse;
                    try {
                        childOrderResponse = addServiceOrderForManage(
                                serviceOrderJsonRequest, adminUserLoginInfo, false);
                    } catch (Exception e) {
                        LOG.error("创建服务订单子订单异常，管理订单ID={}", serviceOrderDto.getId(), e);
                        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                        return new Response<Integer>(1,
                                "子订单创建异常，管理订单已撤回，请联系管理员。", 0);
                    }
                    if (childOrderResponse == null || childOrderResponse.getCode() != 0) {
                        TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
                        String errorMessage = childOrderResponse == null
                                ? "子订单创建失败"
                                : childOrderResponse.getMessage();
                        if (StringUtil.isEmpty(errorMessage)) {
                            errorMessage = "子订单创建失败";
                        }
                        return new Response<Integer>(1,
                                errorMessage + "，管理订单已撤回，请检查参数后重试。", 0);
                    }
                }
            }
            List<ServiceOrderDTO> serviceOrderDTOS = serviceOrderManageService.listChildrenServiceOrder(serviceOrderDto.getId());
            amountAllocation(serviceOrderDTOS);
            return new Response<Integer>(0, "创建成功.", serviceOrderDto.getId());
        }
        return null;
    }

    private String cleanVerifyCode(String verifyCode) {
        if (StringUtil.isEmpty(verifyCode)) {
            return null;
        }
        return verifyCode.replace("$", "").replace("#", "").replace(" ", "");
    }

    /**
     * 子订单币种统一：把子订单的收款金额换算成外层（管理）订单的币种。
     * <p>exchangeRate 的口径是「1 个目标币种折算成多少子订单币种」（系统里 CNY/AUD≈4.98），
     * 因此 CNY→AUD 用除法、AUD→CNY 用乘法；金额统一四舍五入保留 2 位小数。</p>
     */
    private void convertChildOrderCurrency(ServiceOrderJsonRequest child, String targetCurrency, double outerRate) {
        if (child == null || StringUtil.isEmpty(targetCurrency))
            return;
        String childCurrency = child.getCurrency();
        if (StringUtil.isEmpty(childCurrency)) {
            child.setCurrency(targetCurrency);
            return;
        }
        if (childCurrency.equalsIgnoreCase(targetCurrency))
            return;
        Double childRate = parseAmountOrNull(child.getExchangeRate());
        double rate = childRate != null && childRate > 0 ? childRate : outerRate;
        double factor;
        if ("CNY".equalsIgnoreCase(childCurrency) && "AUD".equalsIgnoreCase(targetCurrency)) {
            factor = rate > 0 ? 1d / rate : 0d;
        } else if ("AUD".equalsIgnoreCase(childCurrency) && "CNY".equalsIgnoreCase(targetCurrency)) {
            factor = rate > 0 ? rate : 0d;
        } else {
            LOG.warn("暂不支持的子订单币种换算，保持原样。childCurrency={}, targetCurrency={}, childId={}",
                    childCurrency, targetCurrency, child.getId());
            return;
        }
        if (factor <= 0) {
            LOG.warn("子订单币种换算缺少有效汇率，仅修改币种字段。childCurrency={}, targetCurrency={}, childId={}",
                    childCurrency, targetCurrency, child.getId());
            child.setCurrency(targetCurrency);
            return;
        }
        String originReceived = child.getReceived();
        String originAmount = child.getAmount();
        String originPerAmount = child.getPerAmount();
        child.setReceived(convertAmount(child.getReceived(), factor));
        child.setAmount(convertAmount(child.getAmount(), factor));
        child.setPerAmount(convertAmount(child.getPerAmount(), factor));
        child.setReceivable(convertAmount(child.getReceivable(), factor));
        child.setExpectAmount(convertAmount(child.getExpectAmount(), factor));
        child.setDiscount(convertAmount(child.getDiscount(), factor));
        child.setGst(convertAmount(child.getGst(), factor));
        child.setDeductGst(convertAmount(child.getDeductGst(), factor));
        child.setBonus(convertAmount(child.getBonus(), factor));
        child.setCurrency(targetCurrency);
        LOG.info("子订单币种已换算 {} -> {}（汇率 {}）：received {} -> {}，amount {} -> {}，perAmount {} -> {}，childId={}",
                childCurrency, targetCurrency, rate, originReceived, child.getReceived(),
                originAmount, child.getAmount(), originPerAmount, child.getPerAmount(), child.getId());
    }

    /** 按比例换算金额字符串；空值或非数字时原样返回，避免把空串变成 0。 */
    private String convertAmount(String value, double factor) {
        Double amount = parseAmountOrNull(value);
        if (amount == null)
            return value;
        return BigDecimal.valueOf(amount * factor).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** 解析金额/汇率字符串，兼容带 $ 前缀与千分位逗号；无法解析时返回 null。 */
    private Double parseAmountOrNull(String value) {
        if (StringUtil.isEmpty(value))
            return null;
        try {
            return Double.parseDouble(value.trim().replace("$", "").replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @RequestMapping(value = "/listContractPdfAnalysisCache", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse<List<ContractPdfAnalysisCacheDO>> listContractPdfAnalysisCache(
            @RequestParam(value = "pageNum") int pageNum,
            @RequestParam(value = "pageSize") int pageSize) {
        if (pageNum < 0 || pageSize <= 0) {
            return new ListResponse<>(false, 0, 0, null,
                    "pageNum不能小于0，pageSize必须大于0");
        }
        try {
            int total = contractPdfAnalysisCacheDAO.count();
            int offset = pageNum * pageSize;
            List<ContractPdfAnalysisCacheDO> list =
                    contractPdfAnalysisCacheDAO.list(offset, pageSize);
            return new ListResponse<>(true, pageSize, total, list, "success");
        } catch (Exception e) {
            log.error("查询合同PDF分析缓存失败, pageNum={}, pageSize={}",
                    pageNum, pageSize, e);
            return new ListResponse<>(false, 0, 0, null, e.getMessage());
        }
    }

    private Response<JSONObject> analyzeContractPdfWithCache(File contractPdfFile,
                                                              String filePath,
                                                              Integer requestUserId,
                                                              AdviserDO adviser) throws IOException {
        String fileHash = calculateSha256(contractPdfFile);
        ContractPdfAnalysisCacheDO cached = contractPdfAnalysisCacheDAO.getByFileHash(fileHash);
        if (cached != null) {
            log.info("Using cached contract PDF AI analysis, fileHash={}, status={}",
                    fileHash, cached.getStatus());
            return buildCachedAnalysisResponse(cached);
        }

        ContractPdfAnalysisCacheDO processing = new ContractPdfAnalysisCacheDO();
        processing.setFileHash(fileHash);
        processing.setFileName(truncateFileName(contractPdfFile.getName()));
        processing.setFilePath(filePath);
        processing.setRequestSource(CONTRACT_PDF_ANALYSIS_SOURCE);
        processing.setRequestUserId(requestUserId);
        processing.setAdviserId(adviser == null ? null : adviser.getId());
        processing.setAdviserName(adviser == null ? null : adviser.getName());
        processing.setStatus(PDF_ANALYSIS_PROCESSING);

        // The unique file_hash index makes this reservation atomic across threads and instances.
        if (contractPdfAnalysisCacheDAO.addIfAbsent(processing) == 0) {
            cached = contractPdfAnalysisCacheDAO.getByFileHash(fileHash);
            if (cached == null) {
                String cacheError = "合同PDF AI分析缓存状态异常，请稍后重试";
                saveContractAnalysisFailure(processing, cacheError);
                return new Response<JSONObject>(1, cacheError, null);
            }
            return buildCachedAnalysisResponse(cached);
        }

        try {
            Response<JSONObject> analysisResponse = chartForAI.analyzePdf(contractPdfFile);
            if (analysisResponse == null) {
                analysisResponse = new Response<JSONObject>(1, "DeepSeek未返回分析结果", null);
            }

            boolean success = analysisResponse.getCode() == 0 && analysisResponse.getData() != null;
            String analysisResult = analysisResponse.getData() == null
                    ? null : analysisResponse.getData().toJSONString();
            int updated = contractPdfAnalysisCacheDAO.complete(
                    fileHash,
                    success ? PDF_ANALYSIS_SUCCESS : PDF_ANALYSIS_FAILED,
                    analysisResponse.getCode(),
                    analysisResponse.getMessage(),
                    analysisResult);
            if (updated == 0) {
                String saveError = "合同PDF AI分析结果保存失败";
                log.error("{}, fileHash={}", saveError, fileHash);
                saveContractAnalysisFailure(processing, saveError);
                return new Response<JSONObject>(1, saveError, null);
            }
            return analysisResponse;
        } catch (Exception e) {
            String analysisError = buildContractAnalysisErrorMessage(e);
            log.error("合同PDF AI分析异常, fileHash={}, path={}",
                    fileHash, filePath, e);
            saveContractAnalysisFailure(processing, analysisError);
            return new Response<JSONObject>(1, analysisError, null);
        }
    }

    private void recordContractAnalysisFailure(File contractPdfFile, String filePath,
                                               String analysisError,
                                               AdminUserLoginInfo loginInfo,
                                               AdviserDO adviser) {
        try {
            ContractPdfAnalysisCacheDO failure = new ContractPdfAnalysisCacheDO();
            failure.setFileHash(calculateContractFailureHash(contractPdfFile, filePath));
            failure.setFileName(truncateFileName(contractPdfFile == null
                    ? filePath : contractPdfFile.getName()));
            failure.setFilePath(filePath);
            failure.setRequestSource(CONTRACT_PDF_ANALYSIS_SOURCE);
            failure.setRequestUserId(loginInfo == null ? null : loginInfo.getId());
            failure.setAdviserId(adviser == null ? null : adviser.getId());
            failure.setAdviserName(adviser == null ? null : adviser.getName());
            failure.setStatus(PDF_ANALYSIS_FAILED);
            failure.setResponseCode(1);
            failure.setResponseMessage(analysisError);
            failure.setValidationResult(analysisError);
            saveContractAnalysisFailure(failure, analysisError);
        } catch (Exception recordException) {
            log.error("组装合同PDF分析失败记录异常, path={}",
                    filePath, recordException);
        }
    }

    private void saveContractAnalysisFailure(ContractPdfAnalysisCacheDO failure,
                                             String analysisError) {
        failure.setStatus(PDF_ANALYSIS_FAILED);
        failure.setResponseCode(1);
        failure.setResponseMessage(analysisError);
        if (StringUtil.isEmpty(failure.getValidationResult())) {
            failure.setValidationResult(analysisError);
        }
        try {
            contractPdfAnalysisCacheDAO.saveFailure(failure);
        } catch (Exception cacheException) {
            log.error("保存合同PDF分析失败记录异常, fileHash={}, path={}",
                    failure.getFileHash(), failure.getFilePath(), cacheException);
        }
    }

    private String calculateContractFailureHash(File contractPdfFile, String filePath) {
        if (contractPdfFile != null && contractPdfFile.isFile()) {
            try {
                return calculateSha256(contractPdfFile);
            } catch (Exception e) {
                log.warn("计算合同PDF失败记录文件哈希失败, path={}", filePath, e);
            }
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(("contract-analysis-failure:"
                    + (filePath == null ? "" : filePath)).getBytes(StandardCharsets.UTF_8));
            StringBuilder hash = new StringBuilder(64);
            for (byte value : hashBytes) {
                hash.append(String.format("%02x", value & 0xff));
            }
            return hash.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }

    private String buildContractAnalysisErrorMessage(Exception error) {
        String message = error == null ? null : error.getMessage();
        if (StringUtil.isEmpty(message)) {
            message = error == null ? "未知异常" : error.getClass().getSimpleName();
        }
        return "合同PDF分析异常：" + message;
    }

    private Response<JSONObject> buildCachedAnalysisResponse(ContractPdfAnalysisCacheDO cached) {
        if (PDF_ANALYSIS_PROCESSING.equals(cached.getStatus())) {
            return new Response<JSONObject>(1, "相同合同PDF正在进行AI分析，请稍后重试", null);
        }

        JSONObject analysisResult = null;
        if (StringUtil.isNotEmpty(cached.getAnalysisResult())) {
            try {
                analysisResult = JSON.parseObject(cached.getAnalysisResult());
            } catch (Exception e) {
                String analysisError = "合同PDF AI分析缓存数据损坏，请联系管理员";
                log.error("Cached contract PDF AI analysis result is invalid, fileHash={}",
                        cached.getFileHash(), e);
                saveContractAnalysisFailure(cached, analysisError);
                return new Response<JSONObject>(1, analysisError, null);
            }
        }
        int responseCode = cached.getResponseCode() == null ? 1 : cached.getResponseCode();
        return new Response<JSONObject>(responseCode, cached.getResponseMessage(), analysisResult);
    }

    private void recordContractValidationFailure(File contractPdfFile, String filePath,
                                                 String validationResult, String comparisonData,
                                                 AdviserDO adviser) {
        try {
            String fileHash = calculateSha256(contractPdfFile);
            int updated = contractPdfAnalysisCacheDAO.updateValidationResult(
                    fileHash, filePath, validationResult, comparisonData,
                    adviser == null ? null : adviser.getId(),
                    adviser == null ? null : adviser.getName());
            if (updated == 0) {
                log.error("未找到合同PDF AI缓存记录, fileHash={}, path={}",
                        fileHash, filePath);
            }
        } catch (IOException | RuntimeException e) {
            log.error("保存合同PDF校验结果失败, path={}", filePath, e);
        }
    }

    private AdviserDO resolveValidationAdviser(AdminUserLoginInfo loginInfo) {
        if (loginInfo == null || loginInfo.getApList() == null
                || !loginInfo.getApList().toUpperCase(Locale.ENGLISH).contains("GW")
                || loginInfo.getAdviserId() == null || loginInfo.getAdviserId() <= 0) {
            return null;
        }
        try {
            return adviserDAO.getAdviserById(loginInfo.getAdviserId());
        } catch (RuntimeException e) {
            log.warn("获取合同校验记录顾问信息失败, adminUserId={}, adviserId={}",
                    loginInfo.getId(), loginInfo.getAdviserId(), e);
            return null;
        }
    }

    private String buildContractComparisonData(JSONObject analysisResult,
                                               ServiceOrderDTO serviceOrderDto,
                                               List<ServiceOrderJsonRequest> serviceOrderJson) {
        ContractPdfInfo contractPdfInfo = parseContractAnalysis(analysisResult);

        JSONObject contractExtracted = new JSONObject();
        contractExtracted.put("name", analysisResult.get("name"));
        contractExtracted.put("normalizedName",
                normalizePersonName(contractPdfInfo.getName()));
        contractExtracted.put("total", analysisResult.get("amount"));
        contractExtracted.put("parsedTotal", contractPdfInfo.getAmount());

        JSONObject orderInput = new JSONObject();
        orderInput.put("receivable", BigDecimal.valueOf(serviceOrderDto.getReceivable()));

        Set<Integer> applicantIds = new LinkedHashSet<>();
        for (ServiceOrderJsonRequest childOrder : serviceOrderJson) {
            applicantIds.addAll(getApplicantIds(childOrder));
        }

        JSONArray applicants = new JSONArray();
        for (Integer applicantId : applicantIds) {
            JSONObject applicantData = new JSONObject();
            applicantData.put("applicantId", applicantId);
            try {
                ApplicantDTO applicant = applicantService.getById(applicantId);
                applicantData.put("found", applicant != null);
                if (applicant != null) {
                    String surnameThenFirstname =
                            (safeString(applicant.getSurname()) + " "
                                    + safeString(applicant.getFirstname())).trim();
                    String firstnameThenSurname =
                            (safeString(applicant.getFirstname()) + " "
                                    + safeString(applicant.getSurname())).trim();
                    applicantData.put("surname", applicant.getSurname());
                    applicantData.put("firstname", applicant.getFirstname());
                    applicantData.put("surnameThenFirstname", surnameThenFirstname);
                    applicantData.put("firstnameThenSurname", firstnameThenSurname);
                    applicantData.put("normalizedSurnameThenFirstname",
                            normalizePersonName(surnameThenFirstname));
                    applicantData.put("normalizedFirstnameThenSurname",
                            normalizePersonName(firstnameThenSurname));
                }
            } catch (ServiceException e) {
                applicantData.put("found", false);
                applicantData.put("lookupError", e.getMessage());
            }
            applicants.add(applicantData);
        }
        orderInput.put("applicants", applicants);

        JSONObject comparisonData = new JSONObject();
        comparisonData.put("contractExtracted", contractExtracted);
        comparisonData.put("orderInput", orderInput);
        return JSON.toJSONString(comparisonData, SerializerFeature.WriteMapNullValue);
    }

    private String calculateSha256(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream input = new BufferedInputStream(new FileInputStream(file))) {
                int length;
                while ((length = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, length);
                }
            }
            StringBuilder hash = new StringBuilder(64);
            for (byte value : digest.digest()) {
                hash.append(String.format("%02x", value & 0xff));
            }
            return hash.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }

    private String truncateFileName(String fileName) {
        if (fileName == null || fileName.length() <= 255) {
            return fileName;
        }
        return fileName.substring(fileName.length() - 255);
    }

    private String validateContractPdf(JSONObject analysisResult, ServiceOrderDTO serviceOrderDto,
                                       List<ServiceOrderJsonRequest> serviceOrderJson)
            throws ServiceException {
        ContractPdfInfo contractPdfInfo = parseContractAnalysis(analysisResult);
        List<String> errors = new ArrayList<>();

        boolean applicantMatched = false;
        if (StringUtil.isEmpty(contractPdfInfo.getName())) {
            errors.add("未从合同中提取到学生姓名");
        } else {
            for (ServiceOrderJsonRequest childOrder : serviceOrderJson) {
                for (Integer applicantId : getApplicantIds(childOrder)) {
                    ApplicantDTO applicantById = applicantService.getById(applicantId);
                    if (applicantById != null && isApplicantNameMatched(
                            contractPdfInfo.getName(),
                            applicantById.getSurname(),
                            applicantById.getFirstname())) {
                        applicantMatched = true;
                        break;
                    }
                }
                if (applicantMatched) {
                    break;
                }
            }
            if (!applicantMatched) {
                errors.add("合同学生姓名与所有子订单申请人均不一致");
            }
        }

        BigDecimal contractAmount = contractPdfInfo.getAmount();
        BigDecimal receivableAmount = BigDecimal.valueOf(serviceOrderDto.getReceivable());
        if (contractAmount == null) {
            errors.add("未从合同中提取到Total金额");
        } else if (contractAmount.compareTo(receivableAmount) != 0) {
            errors.add("合同Total金额与主订单receivable不一致");
        }

        // 暂停合同服务项目校验：DeepSeek 返回的 service 暂不用于拦截服务订单创建。
//        boolean serviceMatched = false;
//        if (StringUtil.isEmpty(contractPdfInfo.getServiceCode())) {
//            errors.add("未从合同中提取到服务项目编号");
//        } else {
//            for (ServiceOrderJsonRequest childOrder : serviceOrderJson) {
//                Integer serviceId = parsePositiveInteger(childOrder.getServiceId());
//                if (serviceId == null) {
//                    continue;
//                }
//                ServiceDTO service = serviceService.getServiceById(serviceId);
//                if (service != null && containsServiceCode(service.getCode(), contractPdfInfo.getServiceCode())) {
//                    serviceMatched = true;
//                    break;
//                }
//            }
//            if (!serviceMatched) {
//                errors.add("合同服务项目与所有子订单的服务code均不一致");
//            }
//        }

        return errors.isEmpty() ? null : "合同校验失败：" + String.join("；", errors);
    }

    private File resolveContractPdf(String contractData, HttpServletRequest request) throws IOException {
        String path = contractData == null ? "" : contractData.trim();
        if (path.startsWith("http://") || path.startsWith("https://")) {
            path = new URL(path).getPath();
        } else {
            int queryIndex = path.indexOf('?');
            if (queryIndex >= 0) {
                path = path.substring(0, queryIndex);
            }
        }
        path = URLDecoder.decode(path, "UTF-8").replace('\\', '/');

        int uploadDirIndex = path.indexOf(CONTRACT_UPLOAD_DIR);
        if (uploadDirIndex < 0) {
            throw new IOException("合同文件路径不属于服务订单合同上传目录");
        }
        String relativePath = path.substring(uploadDirIndex + CONTRACT_UPLOAD_DIR.length());
        if (relativePath.isEmpty() || relativePath.contains("/")) {
            throw new IOException("合同文件路径无效");
        }
        if (!relativePath.toLowerCase(Locale.ENGLISH).endsWith(".pdf")) {
            throw new IOException("上传的合同不是PDF文件");
        }

        String uploadedPath = path.substring(uploadDirIndex);
        String uploadedRelativePath = uploadedPath.startsWith("/")
                ? uploadedPath.substring(1) : uploadedPath;
        String contractRelativePath = CONTRACT_UPLOAD_DIR.startsWith("/")
                ? CONTRACT_UPLOAD_DIR.substring(1) : CONTRACT_UPLOAD_DIR;
        boolean isWindows = System.getProperty("os.name", "")
                .toLowerCase(Locale.ENGLISH).contains("win");
        File dataRoot;
        if (isWindows) {
            Object tempDir = request.getServletContext().getAttribute("javax.servlet.context.tempdir");
            if (!(tempDir instanceof File)) {
                throw new IOException("无法取得Tomcat临时工作目录");
            }
            // Windows下MultipartFile.transferTo会把/data解析为Web应用临时目录下的data。
            dataRoot = new File((File) tempDir, "data");
        } else {
            dataRoot = new File("/data");
        }

        File contractRoot = new File(dataRoot, contractRelativePath).getCanonicalFile();
        File completePdfPath = new File(dataRoot, uploadedRelativePath).getCanonicalFile();
        String contractRootPath = contractRoot.getPath() + File.separator;
        if (!completePdfPath.getPath().startsWith(contractRootPath)) {
            throw new IOException("合同文件路径越界");
        }
        File pdfFile = findContractPdfFile(completePdfPath);
        if (pdfFile.length() == 0 || pdfFile.length() > MAX_CONTRACT_PDF_SIZE) {
            throw new IOException("合同PDF为空或超过20MB");
        }
        return pdfFile;
    }

    private File findContractPdfFile(File completePdfPath) throws IOException {
        log.debug("准备读取合同PDF完整路径: {}", completePdfPath.getAbsolutePath());
        if (!completePdfPath.isFile()) {
            throw new IOException("合同PDF文件不存在：" + completePdfPath.getAbsolutePath());
        }
        return completePdfPath;
    }

    private ContractPdfInfo parseContractAnalysis(JSONObject analysisResult) {
        Object amount = analysisResult.get("amount");
        return new ContractPdfInfo(
                analysisResult.getString("name"),
                parseContractAmount(amount == null ? null : String.valueOf(amount)),
                retainDigits(analysisResult.getString("service")));
    }

    private BigDecimal parseContractAmount(String value) {
        if (StringUtil.isEmpty(value)) {
            return null;
        }
        String normalized = value.replace(",", "").replaceAll("[^0-9.\\-]", "");
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean isApplicantNameMatched(String contractName, String surname, String firstname) {
        String normalizedContractName = normalizePersonName(contractName);
        if (normalizedContractName.isEmpty()) {
            return false;
        }
        String surnameThenFirstname = safeString(surname) + " " + safeString(firstname);
        String firstnameThenSurname = safeString(firstname) + " " + safeString(surname);
        return normalizedContractName.equals(normalizePersonName(surnameThenFirstname))
                || normalizedContractName.equals(normalizePersonName(firstnameThenSurname));
    }

    private String normalizePersonName(String value) {
        return value == null ? ""
                : value.replaceAll("[\\s\\p{Punct}]", "").toUpperCase(Locale.ENGLISH);
    }

    private boolean containsServiceCode(String serviceCode, String contractServiceCode) {
        if (StringUtil.isEmpty(serviceCode) || StringUtil.isEmpty(contractServiceCode)) {
            return false;
        }
        Matcher matcher = SERVICE_CODE_PATTERN.matcher(serviceCode);
        while (matcher.find()) {
            if (contractServiceCode.equals(matcher.group())) {
                return true;
            }
        }
        return false;
    }

    private String retainDigits(String value) {
        return value == null ? null : value.replaceAll("\\D", "");
    }

    private Integer parsePositiveInteger(String value) {
        if (StringUtil.isEmpty(value)) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer parseRecommendAdviserId(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }

        String idValue = value.trim();
        if (idValue.startsWith("{")) {
            try {
                JSONObject option = JSONObject.parseObject(idValue);
                Object rawId = option.get("value");
                if (rawId == null) {
                    rawId = option.get("key");
                }
                if (rawId == null) {
                    rawId = option.get("id");
                }
                if (rawId == null) {
                    throw new IllegalArgumentException("推荐顾问选项中缺少value或key。");
                }
                idValue = String.valueOf(rawId).trim();
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("推荐顾问参数格式错误，请传数字ID或包含value的选项对象。", e);
            }
        }

        try {
            return Integer.valueOf(idValue);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("推荐顾问参数格式错误，请传数字ID或包含value的选项对象。", e);
        }
    }

    private Set<Integer> getApplicantIds(ServiceOrderJsonRequest childOrder) {
        Set<Integer> applicantIds = new LinkedHashSet<>();

        // 兼容旧请求中直接传递的 applicantId。
        Integer directApplicantId = parsePositiveInteger(childOrder.getApplicantId());
        if (directApplicantId != null) {
            applicantIds.add(directApplicantId);
        }

        // 当前创建流程与 addServiceOrderForManage 一致，申请人实际存放在该 JSON 字符串中。
        String applicantListJson = childOrder.getServiceOrderApplicantList();
        if (StringUtil.isNotEmpty(applicantListJson)) {
            List<ServiceOrderApplicantDTO> applicantList = JSONObject.parseArray(
                    applicantListJson, ServiceOrderApplicantDTO.class);
            if (!ListUtil.isEmpty(applicantList)) {
                for (ServiceOrderApplicantDTO applicant : applicantList) {
                    if (applicant.getApplicantId() > 0) {
                        applicantIds.add(applicant.getApplicantId());
                    }
                }
            }
        }

        return applicantIds;
    }

    private String safeString(String value) {
        return value == null ? "" : value;
    }

    private static class ContractPdfInfo {
        private final String name;
        private final BigDecimal amount;
        private final String serviceCode;

        private ContractPdfInfo(String name, BigDecimal amount, String serviceCode) {
            this.name = name;
            this.amount = amount;
            this.serviceCode = serviceCode;
        }

        private String getName() {
            return name;
        }

        private BigDecimal getAmount() {
            return amount;
        }

        private String getServiceCode() {
            return serviceCode;
        }
    }

    private void clearVerifyCodeAndRefNo(ServiceOrderDTO serviceOrderDto) {
        serviceOrderDto.setVerifyCode(null);
        serviceOrderDto.setRefNo(null);
    }

    private void amountAllocation(List<ServiceOrderDTO> serviceOrderJson) throws ServiceException {
        if (serviceOrderJson.size() == 1) {
            return;
        }

        int isAllocation = 0;
        for (ServiceOrderDTO serviceOrderDTO : serviceOrderJson) {
            if (serviceOrderDTO.getServiceId() == 16 || serviceOrderDTO.getServiceId() == 14) {
                isAllocation++;
            }
        }
        serviceOrderJson = serviceOrderJson.stream().sorted(Comparator.comparing(ServiceOrderDTO::getServiceId)).collect(Collectors.toList());
        for (ServiceOrderDTO serviceOrderJsonRequest : serviceOrderJson) {
            Double amount600 = 220.00;
            if (isAllocation >= 2 && serviceOrderJsonRequest.getServiceId() == 16) {
                if ("CNY".equalsIgnoreCase(serviceOrderJsonRequest.getCurrency())) {
                    amount600 = amount600 * serviceOrderJsonRequest.getExchangeRate();
                }
                Double receivable = serviceOrderJsonRequest.getReceivable();
                Double received = serviceOrderJsonRequest.getReceived();
                Double amount = serviceOrderJsonRequest.getAmount();
                Double gst = serviceOrderJsonRequest.getGst();
                Double deductGst = serviceOrderJsonRequest.getDeductGst();
                Double expectAmount = serviceOrderJsonRequest.getExpectAmount();
                Double perAmount = serviceOrderJsonRequest.getPerAmount();
                serviceOrderJsonRequest.setReceivable(receivable - amount600);
                serviceOrderJsonRequest.setReceived(received - amount600);
                serviceOrderJsonRequest.setAmount(amount - amount600);
                serviceOrderJsonRequest.setGst(gst - (amount600 / 11));
                serviceOrderJsonRequest.setDeductGst(deductGst - (amount600 / 1.1));
                serviceOrderJsonRequest.setExpectAmount(expectAmount - amount600);
                serviceOrderJsonRequest.setPerAmount(perAmount - amount600);
            }
            if (isAllocation >= 2 && serviceOrderJsonRequest.getServiceId() == 19 && !serviceOrderJsonRequest.isPay()) {
                if ("CNY".equalsIgnoreCase(serviceOrderJsonRequest.getCurrency())) {
                    amount600 = amount600 * serviceOrderJsonRequest.getExchangeRate();
                }
                serviceOrderJsonRequest.setReceivable(amount600);
                serviceOrderJsonRequest.setReceived(amount600);
                serviceOrderJsonRequest.setAmount(amount600);
                serviceOrderJsonRequest.setGst(amount600 / 11);
                serviceOrderJsonRequest.setDeductGst(amount600 / 1.1);
                serviceOrderJsonRequest.setExpectAmount(amount600);
                serviceOrderJsonRequest.setPerAmount(amount600);
                serviceOrderJsonRequest.setInstallment(1);
                serviceOrderJsonRequest.setPay(true);
            }
            serviceOrderService.updateServiceOrder(serviceOrderJsonRequest);
        }

    }

    @RequestMapping(value = "/update", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateServiceOrder(
                                                @RequestParam(value = "id", required = false) Integer id,
                                                @RequestParam(value = "isPay", required = false) String isPay,
                                                @RequestParam(value = "receiveTypeId", required = false) String receiveTypeId,
                                                @RequestParam(value = "receiveDate", required = false) String receiveDate,
                                                @RequestParam(value = "receivable", required = false) String receivable,
                                                @RequestParam(value = "discount", required = false) String discount,
                                                @RequestParam(value = "received", required = false) String received,
                                                @RequestParam(value = "installment", required = false) Integer installment,
                                                @RequestParam(value = "paymentVoucherImageUrl1", required = false) String paymentVoucherImageUrl1,
                                                @RequestParam(value = "paymentVoucherImageUrl2", required = false) String paymentVoucherImageUrl2,
                                                @RequestParam(value = "paymentVoucherImageUrl3", required = false) String paymentVoucherImageUrl3,
                                                @RequestParam(value = "paymentVoucherImageUrl4", required = false) String paymentVoucherImageUrl4,
                                                @RequestParam(value = "paymentVoucherImageUrl5", required = false) String paymentVoucherImageUrl5,
                                                @RequestParam(value = "lowPriceImageUrl", required = false) String lowPriceImageUrl,
                                                @RequestParam(value = "perAmount", required = false) String perAmount,
                                                @RequestParam(value = "amount", required = false) String amount,
                                                @RequestParam(value = "expectAmount", required = false) String expectAmount,
                                                @RequestParam(value = "exchangeRate", required = false) String exchangeRate,
                                                @RequestParam(value = "currency", required = false) String currency,
                                                @RequestParam(value = "gst", required = false) String gst,
                                                @RequestParam(value = "type", required = false) String type,
                                                @RequestParam(value = "deductGst", required = false) String deductGst,
                                                @RequestParam(value = "bonus", required = false) String bonus,
                                                @RequestParam(value = "remarks", required = false) String remarks,
                                                @RequestParam(value = "closedReason", required = false) String closedReason,
                                                @RequestParam(value = "isHistory", required = false) String isHistory,
                                                @RequestParam(value = "verifyCode", required = false) String verifyCode,
                                                @RequestParam(value = "refNo", required = false) String refNo,
                                                @RequestParam(value = "officialData", required = false) String officialData,
                                                @RequestParam(value = "adviserId", required = false) String adviserId,
                                                @RequestParam(value = "userId", required = false) String userId,
                                                @RequestParam(value = "maraId", required = false) String maraId,
                                                @RequestParam(value = "serviceOrderJson", required = false) String serviceOrderJsons,
                                                @RequestParam(value = "contractData", required = false) String contractData,
                                                HttpServletRequest request,
                                                HttpServletResponse response) {
        super.setPostHeader(response);
        ServiceOrderDTO serviceOrderDto;
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        try {
            serviceOrderDto = serviceOrderManageService.getServiceOrderById(id);
            if (serviceOrderDto == null)
				return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            List<ServiceOrderDTO> childrenServiceOrderList = serviceOrderManageService.listChildrenServiceOrder(id);
            for (ServiceOrderDTO serviceOrderDTO : childrenServiceOrderList) {
                VisaDTO firstVisaByServiceOrderId = visaService.getFirstVisaByServiceOrderId(serviceOrderDTO.getId());
                if ((!"PENDING".equalsIgnoreCase(serviceOrderDTO.getState()) || firstVisaByServiceOrderId != null) && contractData.equalsIgnoreCase(serviceOrderDto.getContractData())) {
                    return new Response<Integer>(1, "该订单的子订单已有流程在进行中，不允许修改主订单操作。", null);
                }
            }

            List<ServiceOrderApplicantDTO> serviceOrderApplicantList = null;
            if (StringUtil.isNotEmpty(isPay)) {
                serviceOrderDto.setPay("true".equals(isPay));
            }
            if (StringUtil.isNotEmpty(receiveTypeId)) {
                serviceOrderDto.setReceiveTypeId(Integer.parseInt(receiveTypeId));
            }
            if (StringUtil.isNotEmpty(receiveDate)) {
                serviceOrderDto.setReceiveDate(new Date(Long.parseLong(receiveDate)));
            }
            if (StringUtil.isNotEmpty(receivable)) {
                serviceOrderDto.setReceivable(Double.parseDouble(receivable));
            }
            if (StringUtil.isNotEmpty(discount)) {
                serviceOrderDto.setDiscount(Double.parseDouble(discount));
            }
            if (StringUtil.isNotEmpty(received)) {
                serviceOrderDto.setReceived(Double.parseDouble(received));
            }
            if (installment != null && installment > 0) {
                serviceOrderDto.setInstallment(installment);
            }
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl1)) {
                serviceOrderDto.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
            }
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl2)) {
                serviceOrderDto.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
            }
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl3)) {
                serviceOrderDto.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
            }
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl4)) {
                serviceOrderDto.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
            }
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl5)) {
                serviceOrderDto.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
            }
            if (StringUtil.isNotEmpty(lowPriceImageUrl)) {
                serviceOrderDto.setLowPriceImageUrl(lowPriceImageUrl);
            }
            if (StringUtil.isNotEmpty(perAmount))
                serviceOrderDto.setPerAmount(Double.parseDouble(perAmount));
            if (StringUtil.isNotEmpty(amount))
                serviceOrderDto.setAmount(Double.parseDouble(amount));
            if (StringUtil.isNotEmpty(expectAmount))
                serviceOrderDto.setExpectAmount(Double.parseDouble(expectAmount));
            if (StringUtil.isNotEmpty(currency))
                serviceOrderDto.setCurrency(currency);
            if (StringUtil.isNotEmpty(exchangeRate))
                serviceOrderDto.setExchangeRate(Double.parseDouble(exchangeRate));
            if (StringUtil.isNotEmpty(gst))
                serviceOrderDto.setGst(Double.parseDouble(gst));
            if (StringUtil.isNotEmpty(type) && !"VISA".equalsIgnoreCase(type))
                serviceOrderDto.setType(type);
            if (StringUtil.isNotEmpty(deductGst))
                serviceOrderDto.setDeductGst(Double.parseDouble(deductGst));
            if (StringUtil.isNotEmpty(bonus))
                serviceOrderDto.setBonus(Double.parseDouble(bonus));
            if (StringUtil.isNotEmpty(remarks))
                serviceOrderDto.setRemarks(remarks);
            if (StringUtil.isNotEmpty(closedReason))
                serviceOrderDto.setClosedReason(closedReason);
            if (StringUtil.isNotEmpty(isHistory)) {
                serviceOrderDto.setHistory("1".equals(isHistory));
            }
            if (StringUtil.isNotEmpty(verifyCode))
                serviceOrderDto.setVerifyCode(verifyCode.replace("$", "").replace("#", "").replace(" ", ""));
            if (StringUtil.isNotEmpty(refNo))
                serviceOrderDto.setRefNo(refNo);
            if (StringUtil.isNotEmpty(officialData))
                serviceOrderDto.setOfficialData(officialData);
            if (StringUtil.isNotEmpty(adviserId))
                serviceOrderDto.setAdviserId(StringUtil.toInt(adviserId));
            if (StringUtil.isNotEmpty(userId)) {
                serviceOrderDto.setUserId(StringUtil.toInt(userId));
            }
            if (StringUtil.isNotEmpty(contractData))
                serviceOrderDto.setContractData(contractData);
            int i = serviceOrderManageService.updateServiceOrderManage(serviceOrderDto);
            List<ServiceOrderJsonRequest> serviceOrderJson = new ArrayList<>();
            try {
                ObjectMapper objectMapper = new ObjectMapper();
                objectMapper.findAndRegisterModules();
                // 配置忽略未知属性
                objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
                serviceOrderJson = objectMapper.readValue(
                        serviceOrderJsons,
                        new TypeReference<List<ServiceOrderJsonRequest>>() {}
                );
            } catch (JsonMappingException e) {
                throw new RuntimeException(e);
            } catch (JsonParseException e) {
                throw new RuntimeException(e);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            if (i > 0) {
                if (serviceOrderJson != null && !serviceOrderJson.isEmpty()) {
                    for (ServiceOrderJsonRequest serviceOrderJsonRequest : serviceOrderJson) {
                        serviceOrderJsonRequest.setManageId(serviceOrderDto.getId());
                        serviceOrderJsonRequest.setAdviserId(adviserId);
                        serviceOrderJsonRequest.setReceiveTypeId(receiveTypeId);
                        serviceOrderJsonRequest.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
                        serviceOrderJsonRequest.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
                        serviceOrderJsonRequest.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
                        serviceOrderJsonRequest.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
                        serviceOrderJsonRequest.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
                        serviceOrderJsonRequest.setReceiveDate(receiveDate);
                        serviceOrderJsonRequest.setContractData(contractData);
                        updateServiceOrderForManage(serviceOrderJsonRequest, adminUserLoginInfo);
                    }
                }
                List<ServiceOrderDTO> serviceOrderDTOS = serviceOrderManageService.listChildrenServiceOrder(serviceOrderDto.getId());
                Map<Integer, String> assessmentInstitutions = new HashMap<>();
                if (serviceOrderJson != null) {
                    for (ServiceOrderJsonRequest item : serviceOrderJson) {
                        if (item.getId() != null && item.getAssessmentInstitution() != null)
                            assessmentInstitutions.put(item.getId(), item.getAssessmentInstitution().trim());
                    }
                }
                for (ServiceOrderDTO serviceOrderDTOC : serviceOrderDTOS) {
                    if (assessmentInstitutions.containsKey(serviceOrderDTOC.getId()))
                        serviceOrderDTOC.setAssessmentInstitution(assessmentInstitutions.get(serviceOrderDTOC.getId()));
                    if (serviceOrderDto.getPaymentVoucherImageUrl1() != null && !serviceOrderDto.getPaymentVoucherImageUrl1().equalsIgnoreCase(serviceOrderDTOC.getPaymentVoucherImageUrl1())) {
                        serviceOrderDTOC.setPaymentVoucherImageUrl1(serviceOrderDto.getPaymentVoucherImageUrl1());
                    }
                    if (serviceOrderDto.getPaymentVoucherImageUrl2() != null && !serviceOrderDto.getPaymentVoucherImageUrl2().equalsIgnoreCase(serviceOrderDTOC.getPaymentVoucherImageUrl2())) {
                        serviceOrderDTOC.setPaymentVoucherImageUrl2(serviceOrderDto.getPaymentVoucherImageUrl2());
                    }
                    if (serviceOrderDto.getPaymentVoucherImageUrl3() != null && !serviceOrderDto.getPaymentVoucherImageUrl3().equalsIgnoreCase(serviceOrderDTOC.getPaymentVoucherImageUrl3())) {
                        serviceOrderDTOC.setPaymentVoucherImageUrl3(serviceOrderDto.getPaymentVoucherImageUrl3());
                    }
                    if (serviceOrderDto.getPaymentVoucherImageUrl4() != null && !serviceOrderDto.getPaymentVoucherImageUrl4().equalsIgnoreCase(serviceOrderDTOC.getPaymentVoucherImageUrl3())) {
                        serviceOrderDTOC.setPaymentVoucherImageUrl4(serviceOrderDto.getPaymentVoucherImageUrl4());
                    }
                    if (serviceOrderDto.getPaymentVoucherImageUrl5() != null && !serviceOrderDto.getPaymentVoucherImageUrl5().equalsIgnoreCase(serviceOrderDTOC.getPaymentVoucherImageUrl3())) {
                        serviceOrderDTOC.setPaymentVoucherImageUrl5(serviceOrderDto.getPaymentVoucherImageUrl5());
                    }
                    serviceOrderService.updateServiceOrder(serviceOrderDTOC);
                }
            }
            return new Response<Integer>(0, "修改成功");
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }

    }

    @RequestMapping(value = "/updateSubOrder", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateServiceOrder(@RequestParam(value = "id") int id,
                                                @RequestParam(value = "peopleNumber", required = false) Integer peopleNumber,
                                                @RequestParam(value = "peopleType", required = false) String peopleType,
                                                @RequestParam(value = "peopleRemarks", required = false) String peopleRemarks,
                                                @RequestParam(value = "serviceId", required = false) String serviceId,
                                                @RequestParam(value = "schoolId", required = false) String schoolId,
                                                @RequestParam(value = "urgentState", required = false) String urgentState,
                                                @RequestParam(value = "isSettle", required = false) String isSettle,
                                                @RequestParam(value = "isDepositUser", required = false) String isDepositUser,
                                                @RequestParam(value = "subagencyId", required = false) String subagencyId,
                                                @RequestParam(value = "isPay", required = false) String isPay,
                                                @RequestParam(value = "receiveTypeId", required = false) String receiveTypeId,
                                                @RequestParam(value = "receiveDate", required = false) String receiveDate,
                                                @RequestParam(value = "receivable", required = false) String receivable,
                                                @RequestParam(value = "discount", required = false) String discount,
                                                @RequestParam(value = "received", required = false) String received,
                                                @RequestParam(value = "installment", required = false) Integer installment,
                                                @RequestParam(value = "paymentVoucherImageUrl1", required = false) String paymentVoucherImageUrl1,
                                                @RequestParam(value = "paymentVoucherImageUrl2", required = false) String paymentVoucherImageUrl2,
                                                @RequestParam(value = "paymentVoucherImageUrl3", required = false) String paymentVoucherImageUrl3,
                                                @RequestParam(value = "paymentVoucherImageUrl4", required = false) String paymentVoucherImageUrl4,
                                                @RequestParam(value = "paymentVoucherImageUrl5", required = false) String paymentVoucherImageUrl5,
                                                @RequestParam(value = "invoiceVoucherImageUrl1", required = false) String invoiceVoucherImageUrl1,
                                                @RequestParam(value = "invoiceVoucherImageUrl2", required = false) String invoiceVoucherImageUrl2,
                                                @RequestParam(value = "invoiceVoucherImageUrl3", required = false) String invoiceVoucherImageUrl3,
                                                @RequestParam(value = "invoiceVoucherImageUrl4", required = false) String invoiceVoucherImageUrl4,
                                                @RequestParam(value = "invoiceVoucherImageUrl5", required = false) String invoiceVoucherImageUrl5,
                                                @RequestParam(value = "kjPaymentImageUrl1", required = false) String kjPaymentImageUrl1,
                                                @RequestParam(value = "kjPaymentImageUrl2", required = false) String kjPaymentImageUrl2,
                                                @RequestParam(value = "lowPriceImageUrl", required = false) String lowPriceImageUrl,
                                                @RequestParam(value = "perAmount", required = false) String perAmount,
                                                @RequestParam(value = "amount", required = false) String amount,
                                                @RequestParam(value = "expectAmount", required = false) String expectAmount,
                                                @RequestParam(value = "currency", required = false) String currency,
                                                @RequestParam(value = "exchangeRate", required = false) String exchangeRate,
                                                @RequestParam(value = "gst", required = false) String gst,
                                                @RequestParam(value = "deductGst", required = false) String deductGst,
                                                @RequestParam(value = "bonus", required = false) String bonus,
                                                @RequestParam(value = "userId", required = false) String userId,
                                                @RequestParam(value = "applicantId", required = false) String applicantId,
                                                @RequestParam(value = "applicantBirthday", required = false) String applicantBirthday,
                                                @RequestParam(value = "serviceOrderApplicantList", required = false) String serviceOrderApplicantListJson,
                                                @RequestParam(value = "servicePackageIdsEOI", required = false) String servicePackageIdsEOI,
                                                @RequestParam(value = "servicePackageIds", required = false) String servicePackageIds,
                                                @RequestParam(value = "maraId", required = false) String maraId,
                                                @RequestParam(value = "adviserId", required = false) String adviserId,
                                                @RequestParam(value = "officialId", required = false) String officialId,
                                                @RequestParam(value = "remarks", required = false) String remarks,
                                                @RequestParam(value = "closedReason", required = false) String closedReason, HttpServletRequest request,
                                                @RequestParam(value = "information", required = false) String information,
                                                @RequestParam(value = "isHistory", required = false) String isHistory,
                                                @RequestParam(value = "nutCloud", required = false) String nutCloud,
                                                @RequestParam(value = "serviceAssessId", required = false) String serviceAssessId,
                                                @RequestParam(value = "assessmentInstitution", required = false) String assessmentInstitution,
                                                @RequestParam(value = "verifyCode", required = false) String verifyCode,
                                                @RequestParam(value = "refNo", required = false) String refNo,
                                                @RequestParam(value = "courseId", required = false) Integer courseId,
                                                @RequestParam(value = "schoolInstitutionLocationId", required = false) Integer schoolInstitutionLocationId,
                                                @RequestParam(value = "institutionTradingName", required = false) String institutionTradingName,
                                                @RequestParam(value = "bindingOrderId", required = false) Integer bindingOrder,
                                                @RequestParam(value = "expectTimeEnrollment", required = false) String expectTimeEnrollment,
                                                @RequestParam(value = "isApplyVisa", required = false) Boolean isApplyVisa,
                                                @RequestParam(value = "visaNumber", required = false) String visaNumber,
                                                @RequestParam(value = "insuranceCompany", required = false) String insuranceCompany, // 保险公司id
                                                @RequestParam(value = "hasInsurance", required = false) String hasInsurance, // 是否购买保险
                                                @RequestParam(value = "isTransfer", required = false) String isTransfer, // 是否为中转订单
                                                @RequestParam(value = "transferRemarks", required = false) String transferRemarks, // 是否为中转订单
                                                @RequestParam(value = "offerUrl", required = false) String offerUrl, // 是否为中转订单
                                                @RequestParam(value = "offerType", required = false) String offerType, // 是否为中转订单
                                                @RequestParam(value = "officialData", required = false) String officialData,
                                                @RequestParam(value = "scoreOptions", required = false) String scoreOptions,
                                                @RequestParam(value = "zeroScoreOptions", required = false) String zeroScoreOptions,
                                                @RequestParam(value = "scoreState", required = false) String scoreState,
                                                @RequestParam(value = "scoreMark", required = false) String scoreMark,
                                                @RequestParam(value = "type", required = false) String type,
                                                @RequestParam(value = "eoiType", required = false) String eoiType,
                                                @RequestParam(value = "isCOE", required = false) String isCOE,
                                                @RequestParam(value = "recommendAdviserId", required = false) String recommendAdviserIdParam,
                                                HttpServletResponse response) {
        super.setPostHeader(response);
        ServiceOrderDTO serviceOrderDto;
        try {
            Integer recommendAdviserId;
            try {
                recommendAdviserId = parseRecommendAdviserId(recommendAdviserIdParam);
            } catch (IllegalArgumentException e) {
                return new Response<Integer>(1, e.getMessage(), 0);
            }
            serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            if (recommendAdviserId != null) {
                if (recommendAdviserId < 0 || (recommendAdviserId > 0
                        && adviserDAO.getAdviserById(recommendAdviserId) == null)) {
                    return new Response<Integer>(1, "推荐顾问不存在，请检查推荐顾问id。", 0);
                }
                if (recommendAdviserId > 0 && recommendAdviserId == serviceOrderDto.getAdviserId()) {
                    return new Response<Integer>(1, "本来顾问和推荐顾问不能是同一个人。", 0);
                }
            }
            if (officialId != null && !StringUtil.equals(officialId, serviceOrderDto.getOfficialId() + ""))
                LOG.warn("文案ID不一致，可能有修改! (id:" + id + ",officialId:" + officialId + ",soOfficialId:"
                        + serviceOrderDto.getOfficialId() + ")");
            List<ServiceOrderApplicantDTO> serviceOrderApplicantList = null;
            if (StringUtil.isNotEmpty(serviceOrderApplicantListJson))
                serviceOrderApplicantList = JSONObject.parseArray(serviceOrderApplicantListJson,
                        ServiceOrderApplicantDTO.class);
            ServiceOrderAndManage serviceOrderAndManage = serviceOrderManageService.getServiceOrderAndManageById(id);
            if ("SIV".equalsIgnoreCase(type) || "NSV".equalsIgnoreCase(type)) {
                List<ServiceOrderDTO> ziServiceOrderById = serviceOrderService.getZiServiceOrderById(id);
                for (ServiceOrderDTO serviceOrderDTO : ziServiceOrderById) {
                    if (!"PENDING".equalsIgnoreCase(serviceOrderDTO.getState())) {
                        return new Response<Integer>(1, "该订单的子订单已有流程在进行中，不允许修改主订单操作。", null);
                    }
                }
            }
            if (ObjectUtil.isNotNull(serviceOrderAndManage) && received != null) {
                double received1 = serviceOrderDto.getReceived();
                if (Double.compare(received1, Double.parseDouble(received)) != 0) {
                    VisaDTO firstVisaByServiceOrderId = visaService.getFirstVisaByServiceOrderId(id);
                    if (ObjectUtil.isNotNull(firstVisaByServiceOrderId)) {
                        return new Response<Integer>(1, "该订单已生成佣金订单，修改失败，请核实。", null);
                    }
                }
            }
            if (serviceOrderDto.getApplicantParentId() > 0) {
                VisaDTO firstVisaByServiceOrderId = visaService.getFirstVisaByServiceOrderId(serviceOrderDto.getApplicantParentId());
                if (ObjectUtil.isNotNull(firstVisaByServiceOrderId)) {
                    return new Response<Integer>(1, "该订单已生成佣金订单，修改失败，请核实。", null);
                }
            }
            Response<Integer> res = updateOne(serviceOrderDto, type, peopleNumber, peopleType, peopleRemarks, serviceId,
                    schoolId, urgentState, isSettle, isDepositUser, subagencyId, isPay, receiveTypeId, receiveDate,
                    receivable, discount, received, installment, paymentVoucherImageUrl1, paymentVoucherImageUrl2,
                    paymentVoucherImageUrl3, paymentVoucherImageUrl4, paymentVoucherImageUrl5, invoiceVoucherImageUrl1,
                    invoiceVoucherImageUrl2, invoiceVoucherImageUrl3, invoiceVoucherImageUrl4, invoiceVoucherImageUrl5,
                    kjPaymentImageUrl1, kjPaymentImageUrl2, lowPriceImageUrl, perAmount, amount, expectAmount, currency,
                    exchangeRate, gst, deductGst, bonus, userId, applicantId, applicantBirthday,
                    serviceOrderApplicantList, maraId, adviserId, officialId, remarks, closedReason, information,
                    isHistory, nutCloud, serviceAssessId, assessmentInstitution, verifyCode, refNo, courseId, schoolInstitutionLocationId,
                    institutionTradingName, bindingOrder, expectTimeEnrollment, isApplyVisa, visaNumber, insuranceCompany,
                    hasInsurance, isTransfer, transferRemarks, servicePackageIds, offerUrl, offerType, officialData, scoreOptions, scoreState, scoreMark, eoiType, isCOE, zeroScoreOptions, recommendAdviserId);
            if (res != null && res.getCode() == 0) {
                List<ServiceOrderDTO> cList = new ArrayList<>();
                if ("SIV".equalsIgnoreCase(serviceOrderDto.getType())
                        || "NSV".equalsIgnoreCase(serviceOrderDto.getType())) {
                    cList = serviceOrderService.listServiceOrder(serviceOrderDto.getType(), null, null, null, null,
                            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                            null, id, 0, false, 0, 100, null, null, null, null, null, null, null, null, null, null, null, null, null);
                } else if ("VISA".equalsIgnoreCase(serviceOrderDto.getType())) {
                    cList = serviceOrderService.listServiceOrder(serviceOrderDto.getType(), null, null, null, null,
                            null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                            null, 0, id, false, 0, 100, null, null, null, null, null, null, null, null, null, null, null, null, null);
                }
                cList.forEach(cServiceOrderDto -> {
                    Response<Integer> cRes = updateOne(cServiceOrderDto, null, peopleNumber, peopleType, peopleRemarks,
                            serviceId, schoolId, urgentState, isSettle, isDepositUser, subagencyId, isPay,
                            receiveTypeId, receiveDate, receivable, discount, received, installment,
                            paymentVoucherImageUrl1, paymentVoucherImageUrl2, paymentVoucherImageUrl3,
                            paymentVoucherImageUrl4, paymentVoucherImageUrl5, invoiceVoucherImageUrl1,
                            invoiceVoucherImageUrl2, invoiceVoucherImageUrl3, invoiceVoucherImageUrl4,
                            invoiceVoucherImageUrl5, kjPaymentImageUrl1, kjPaymentImageUrl2, lowPriceImageUrl,
                            perAmount, amount, expectAmount, currency, exchangeRate, gst, deductGst, bonus, userId,
                            null, null, null, maraId, adviserId, officialId, remarks, closedReason, information,
                            isHistory, nutCloud, serviceAssessId, assessmentInstitution, verifyCode, refNo, courseId,
                            schoolInstitutionLocationId, institutionTradingName, null, null, null, null,
                            insuranceCompany, hasInsurance, isTransfer, transferRemarks, servicePackageIds, offerUrl, offerType, officialData, scoreOptions, scoreState, scoreMark, eoiType, isCOE, zeroScoreOptions, recommendAdviserId);
                    if (cRes.getCode() > 0)
                        res.setMessage(res.getMessage() + ";" + cRes.getMessage());
                });
                if ("SIV".equalsIgnoreCase(serviceOrderDto.getType()) && StringUtil.isNotEmpty(servicePackageIdsEOI)) {
                    List<String> servicePackageIdsEOIs = new ArrayList<>(Arrays.asList(servicePackageIdsEOI.split(",")));
                    ServiceOrderDTO serviceOrderDTO = cList.stream().filter(ServiceOrderDTO -> ServiceOrderDTO.getEOINumber() != null).max(Comparator.comparing(ServiceOrderDTO::getEOINumber)).get();
                    Map<Integer, ServiceOrderDTO> collect = cList.stream().collect(Collectors.toMap(ServiceOrderDTO::getServicePackageId, Function.identity(), (v1, v2) -> v2));
                    servicePackageIdsEOIs.forEach(e->{
                        int i = Integer.parseInt(e);
                        if (ObjectUtil.isNull(collect.get(i))) {
                            serviceOrderDTO.setServicePackageId(Integer.parseInt(e));
                            serviceOrderDTO.setState("PENDING");
                            serviceOrderDTO.setEOINumber(serviceOrderDTO.getEOINumber() + 1);
                            try {
                                if (StringUtil.isEmpty(serviceOrderDTO.getIsInsuranceCompany())) {
                                    serviceOrderDTO.setIsInsuranceCompany(null);
                                }
                                serviceOrderService.addServiceOrder(serviceOrderDTO);
                                ServiceOrderAndManage serviceOrderAndManage1 = new ServiceOrderAndManage();
                                serviceOrderAndManage1.setServiceOrderManageId(serviceOrderAndManage.getServiceOrderManageId());
                                serviceOrderAndManage1.setServiceOrderId(serviceOrderDTO.getId());
                                serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage1);
                            } catch (ServiceException ex) {
                                throw new RuntimeException(ex);
                            }
                        }
                    });
                    serviceOrderDto.setEOINumber(servicePackageIdsEOIs.size());
                    serviceOrderService.updateServiceOrder(serviceOrderDto);
                }
            }
            return res;
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }

    }



    private void updateServiceOrderForManage(ServiceOrderJsonRequest serviceOrderJsonRequest, AdminUserLoginInfo adminUserLoginInfo) throws ServiceException {
        Integer id = serviceOrderJsonRequest.getId();
        if (id == null || id == 0) {
            addServiceOrderForManage(serviceOrderJsonRequest, adminUserLoginInfo, true);
        }
//        Integer manageId = serviceOrderJsonRequest.getManageId();
//        String type = serviceOrderJsonRequest.getType();
//        String isPay = serviceOrderJsonRequest.getIsPay();
//        String servicePackageIds = serviceOrderJsonRequest.getServicePackageIds();
//        List<String> servicePackageIdListTmp = new ArrayList<>();
//        List<String> servicePackageIdsEOIListT = new ArrayList<>();
//        if (StringUtil.isNotEmpty(servicePackageIds)) {
//            servicePackageIdListTmp = new ArrayList<>(Arrays.asList(servicePackageIds.split(",")));
//        }
//        if (!servicePackageIdListTmp.isEmpty()) {
//            servicePackageIds = String.join(",", servicePackageIdListTmp.stream().map(String::valueOf).toArray(String[]::new));
//        }
//        String servicePackageIdsEOI = "";
//        String servicePackageIdsEOIs = serviceOrderJsonRequest.getServicePackageIdsEOI();
//        if (StringUtil.isNotEmpty(servicePackageIdsEOIs)) {
//            servicePackageIdsEOIListT = new ArrayList<>(Arrays.asList(servicePackageIdsEOIs.split(",")));
//        }
//        if (!servicePackageIdsEOIListT.isEmpty()) {
//            servicePackageIdsEOI = String.join(",", servicePackageIdsEOIListT.stream().map(String::valueOf).toArray(String[]::new));
//        }
//        Integer peopleNumber = serviceOrderJsonRequest.getPeopleNumber();
//        String peopleType = serviceOrderJsonRequest.getPeopleType();
//        String peopleRemarks = serviceOrderJsonRequest.getPeopleRemarks();
//        String serviceId = serviceOrderJsonRequest.getServiceId();
//        Integer schoolId = serviceOrderJsonRequest.getSchoolId();
//        Integer schoolInstitutionLocationId = serviceOrderJsonRequest.getSchoolInstitutionLocationId();
//        String isSettle = serviceOrderJsonRequest.getIsSettle();
//        Integer courseId = serviceOrderJsonRequest.getCourseId();
//        String urgentState = serviceOrderJsonRequest.getUrgentState();
//        String isDepositUser = serviceOrderJsonRequest.getIsDepositUser();
//        String subagencyId = serviceOrderJsonRequest.getSubagencyId();
//        String receiveTypeId = serviceOrderJsonRequest.getReceiveTypeId();
//        String receiveDate = serviceOrderJsonRequest.getReceiveDate();
//        String discount = serviceOrderJsonRequest.getDiscount();
//        String received = serviceOrderJsonRequest.getReceived();
//        String receivable = serviceOrderJsonRequest.getReceivable();
//        Integer installment = serviceOrderJsonRequest.getInstallment();
//        String paymentVoucherImageUrl1 = serviceOrderJsonRequest.getPaymentVoucherImageUrl1();
//        String paymentVoucherImageUrl2 = serviceOrderJsonRequest.getPaymentVoucherImageUrl2();
//        String paymentVoucherImageUrl3 = serviceOrderJsonRequest.getPaymentVoucherImageUrl3();
//        String paymentVoucherImageUrl4 = serviceOrderJsonRequest.getPaymentVoucherImageUrl4();
//        String paymentVoucherImageUrl5 = serviceOrderJsonRequest.getPaymentVoucherImageUrl5();
//        String lowPriceImageUrl = serviceOrderJsonRequest.getLowPriceImageUrl();
//        String perAmount = serviceOrderJsonRequest.getPerAmount();
//        String amount = serviceOrderJsonRequest.getAmount();
//        String expectAmount = serviceOrderJsonRequest.getExpectAmount();
//        String currency = serviceOrderJsonRequest.getCurrency();
//        String exchangeRate = serviceOrderJsonRequest.getExchangeRate();
//        String gst = serviceOrderJsonRequest.getGst();
//        String deductGst = serviceOrderJsonRequest.getDeductGst();
//        String bonus = serviceOrderJsonRequest.getBonus();
//        String userId = serviceOrderJsonRequest.getUserId();
//        String maraId = serviceOrderJsonRequest.getMaraId();
//        String adviserId = serviceOrderJsonRequest.getAdviserId();
//        String officialId = serviceOrderJsonRequest.getOfficialId();
//        String remarks = serviceOrderJsonRequest.getRemarks();
//        String closedReason = serviceOrderJsonRequest.getClosedReason();
//        String information = serviceOrderJsonRequest.getInformation();
//        String isHistory = serviceOrderJsonRequest.getIsHistory();
//        String nutCloud = serviceOrderJsonRequest.getNutCloud();
//        String serviceAssessId = serviceOrderJsonRequest.getServiceAssessId();
//        String verifyCode = serviceOrderJsonRequest.getVerifyCode();
//        String refNo = serviceOrderJsonRequest.getRefNo();
//        String institutionTradingName = serviceOrderJsonRequest.getInstitutionTradingName();
//        String invoiceVoucherImageUrl1 = serviceOrderJsonRequest.getInvoiceVoucherImageUrl1();
//        String invoiceVoucherImageUrl2 = serviceOrderJsonRequest.getInvoiceVoucherImageUrl2();
//        String invoiceVoucherImageUrl3 = serviceOrderJsonRequest.getInvoiceVoucherImageUrl3();
//        String invoiceVoucherImageUrl4 = serviceOrderJsonRequest.getInvoiceVoucherImageUrl4();
//        String invoiceVoucherImageUrl5 = serviceOrderJsonRequest.getInvoiceVoucherImageUrl5();
//        String applicantId = serviceOrderJsonRequest.getApplicantId();
//        String serviceOrderApplicantListJson = serviceOrderJsonRequest.getServiceOrderApplicantList();
//        List<ServiceOrderApplicantDTO> serviceOrderApplicantList = null;
//        if (StringUtil.isNotEmpty(serviceOrderApplicantListJson))
//            serviceOrderApplicantList = JSONObject.parseArray(serviceOrderApplicantListJson,
//                    ServiceOrderApplicantDTO.class);
//        String applicantBirthday = serviceOrderJsonRequest.getApplicantBirthday();
//        String insuranceCompany = serviceOrderJsonRequest.getInsuranceCompany();
//        Integer bindingOrder = serviceOrderJsonRequest.getBindingOrder();
//        String hasInsurance = serviceOrderJsonRequest.getHasInsurance();
//        String isTransfer = serviceOrderJsonRequest.getIsTransfer();
//        String transferRemarks = serviceOrderJsonRequest.getTransferRemarks();
//        String offerUrl = serviceOrderJsonRequest.getOfferUrl();
//        String officialData = serviceOrderJsonRequest.getOfficialData();
//        String kjPaymentImageUrl1 = serviceOrderJsonRequest.getKjPaymentImageUrl1();
//        String kjPaymentImageUrl2 = serviceOrderJsonRequest.getKjPaymentImageUrl2();
//        String expectTimeEnrollment = serviceOrderJsonRequest.getExpectTimeEnrollment();
//        Boolean isApplyVisa = serviceOrderJsonRequest.getIsApplyVisa();
//        String visaNumber = serviceOrderJsonRequest.getVisaNumber();
//        String scoreOptions = serviceOrderJsonRequest.getScoreOptions();
//        String scoreState = serviceOrderJsonRequest.getScoreState();
//        String scoreMark = serviceOrderJsonRequest.getScoreMark();
//        String offerType = serviceOrderJsonRequest.getOfferType();
//        ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
//        Response<Integer> res = updateOne(serviceOrderDto, type, peopleNumber, peopleType, peopleRemarks, serviceId,
//                String.valueOf(schoolId), urgentState, isSettle, isDepositUser, subagencyId, isPay, receiveTypeId, receiveDate,
//                receivable, discount, received, installment, paymentVoucherImageUrl1, paymentVoucherImageUrl2,
//                paymentVoucherImageUrl3, paymentVoucherImageUrl4, paymentVoucherImageUrl5, invoiceVoucherImageUrl1,
//                invoiceVoucherImageUrl2, invoiceVoucherImageUrl3, invoiceVoucherImageUrl4, invoiceVoucherImageUrl5,
//                kjPaymentImageUrl1, kjPaymentImageUrl2, lowPriceImageUrl, perAmount, amount, expectAmount, currency,
//                exchangeRate, gst, deductGst, bonus, userId, applicantId, applicantBirthday,
//                serviceOrderApplicantList, maraId, adviserId, officialId, remarks, closedReason, information,
//                isHistory, nutCloud, serviceAssessId, verifyCode, refNo, courseId, schoolInstitutionLocationId,
//                institutionTradingName, bindingOrder, expectTimeEnrollment, isApplyVisa, visaNumber, insuranceCompany,
//                hasInsurance, isTransfer, transferRemarks, servicePackageIds, offerUrl, offerType, officialData, scoreOptions, scoreState, scoreMark);




    }

    /*
    * 独立技术移民添加EOI数量
    *
    * */
    @RequestMapping(value = "/sivUpdateEOI", method = RequestMethod.POST)
    @ResponseBody
    Response<Integer> sivUpdateEOI(@RequestParam(value = "id") int id,
                                   @RequestParam(value = "servicePackageIdsEOI") String servicePackageIdsEOI, HttpServletResponse response) {
        super.setPostHeader(response);
        ServiceOrderDTO serviceOrderDto;
        try {
            serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            List<ServiceOrderDTO> cList = new ArrayList<>();
            cList = serviceOrderService.listServiceOrder(serviceOrderDto.getType(), null, null, null, null,
                        null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                        null, id, 0, false, 0, 100, null, null, null, null, null, null, null, null, null, null, null, null, null);
            List<String> servicePackageIdsEOIs = new ArrayList<>(Arrays.asList(servicePackageIdsEOI.split(",")));
            if (servicePackageIdsEOIs.size() > 6) {
                return new Response<Integer>(1, "单个打包签证EOI数量最多允许6个，请核实", null);
            }
            ServiceOrderDTO serviceOrderDTO = cList.stream().filter(ServiceOrderDTO -> ServiceOrderDTO.getEOINumber() != null).max(Comparator.comparing(ServiceOrderDTO::getEOINumber)).get();
            Map<Integer, ServiceOrderDTO> collect = cList.stream().collect(Collectors.toMap(ServiceOrderDTO::getServicePackageId, Function.identity(), (v1, v2) -> v2));
            servicePackageIdsEOIs.forEach(e->{
                int i = Integer.parseInt(e);
                if (ObjectUtil.isNull(collect.get(i))) {
                    serviceOrderDTO.setServicePackageId(Integer.parseInt(e));
                    serviceOrderDTO.setState("PENDING");
                    serviceOrderDTO.setEOINumber(serviceOrderDTO.getEOINumber() + 1);
                    try {
                        if (StringUtil.isEmpty(serviceOrderDTO.getIsInsuranceCompany())) {
                            serviceOrderDTO.setIsInsuranceCompany(null);
                        }
                        int i1 = serviceOrderService.addServiceOrder(serviceOrderDTO);
                        if (i1 > 0) {
                            ServiceOrderApplicantDTO serviceOrderApplicantDO = new ServiceOrderApplicantDTO();
                            serviceOrderApplicantDO.setApplicantId(serviceOrderDTO.getApplicantId());
                            serviceOrderApplicantDO.setServiceOrderId(serviceOrderDTO.getId());
                            serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDO);
                            ServiceOrderDTO serviceOrderDTO1 = serviceOrderManageService.getserviceOrderManageByServiceOrderId(id);
                            ServiceOrderAndManage serviceOrderAndManage = new ServiceOrderAndManage();
                            serviceOrderAndManage.setServiceOrderId(serviceOrderDTO.getId());
                            serviceOrderAndManage.setServiceOrderManageId(serviceOrderDTO1.getId());
                            serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                        }
                    } catch (ServiceException ex) {
                        throw new RuntimeException(ex);
                    }
                }
            });
            serviceOrderDto.setEOINumber(servicePackageIdsEOIs.size());
            serviceOrderService.updateServiceOrder(serviceOrderDto);
            return new Response<Integer>(0, id);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }


    /*
     * 独立技术移民添加EOI数量
     *
     * */
    @RequestMapping(value = "/visaUpdateEOI", method = RequestMethod.POST)
    @ResponseBody
    Response<Integer> visaUpdateEOI(@RequestParam(value = "id") int id,
                                    @RequestParam(value = "servicePackageIdsEOI") String servicePackageIdsEOI, HttpServletResponse response) {
        super.setPostHeader(response);
        ServiceOrderDTO serviceOrderDto;
        try {
            serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            List<ServiceOrderDTO> cList = new ArrayList<>();
            cList = serviceOrderService.listServiceOrder(serviceOrderDto.getType(), null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                    null, id, 0, false, 0, 100, null, null, null, null, null, null, null, null, null, null, null, null, null);
            ServiceOrderDTO serviceOrderDTO = cList.stream().filter(ServiceOrderDTO -> ServiceOrderDTO.getEOINumber() != null).max(Comparator.comparing(ServiceOrderDTO::getEOINumber)).get();
            ServiceDO serviceById = serviceDAO.getServiceById(serviceOrderDto.getServiceId());
            List<String> servicePackageIdsEOIs = new ArrayList<>(Arrays.asList(servicePackageIdsEOI.split(",")));
            if ("EOI - Offshore".equalsIgnoreCase(serviceById.getCode()) && servicePackageIdsEOIs.size() > 15) {
                return new Response<Integer>(1, "签证EOI - Offshore数量最多允许15个，请核实", null);
            }
            if (!"EOI - Offshore".equalsIgnoreCase(serviceById.getCode()) && servicePackageIdsEOIs.size() > 6) {
                return new Response<Integer>(1, "签证EOI数量最多允许6个，请核实", null);
            }
            for (String packageIdsEOIs : servicePackageIdsEOIs) {
                String[] split = packageIdsEOIs.split("-");
                ServiceOrderDO serviceOrderDO = serviceOrderDAO.getServiceForAssessId(StringUtil.toInt(split[0]),StringUtil.toInt(split[1]),id);
                if (serviceOrderDO == null) {
                    serviceOrderDTO.setServicePackageId(Integer.parseInt(split[0]));
                    serviceOrderDTO.setState("PENDING");
                    serviceOrderDTO.setEOINumber(serviceOrderDTO.getEOINumber() + 1);
                    if (StringUtil.isEmpty(serviceOrderDTO.getIsInsuranceCompany())) {
                        serviceOrderDTO.setIsInsuranceCompany(null);
                    }
                    serviceOrderDTO.setIsInsertEoi(true);
                    int i1 = serviceOrderService.addServiceOrder(serviceOrderDTO);
                    if (i1 > 0) {
                        ServiceOrderApplicantDTO serviceOrderApplicantDO = new ServiceOrderApplicantDTO();
                        serviceOrderApplicantDO.setApplicantId(serviceOrderDTO.getApplicantId());
                        serviceOrderApplicantDO.setServiceOrderId(serviceOrderDTO.getId());
                        serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDO);
                        ServiceOrderDTO serviceOrderDTO1 = serviceOrderManageService.getserviceOrderManageByServiceOrderId(id);
                        ServiceOrderAndManage serviceOrderAndManage = new ServiceOrderAndManage();
                        serviceOrderAndManage.setServiceOrderId(serviceOrderDTO.getId());
                        serviceOrderAndManage.setServiceOrderManageId(serviceOrderDTO1.getId());
                        serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                    }
                }
            }
            serviceOrderDto.setIsInsertEoi(true);
            serviceOrderDto.setEOINumber(servicePackageIdsEOIs.size());
            serviceOrderService.updateServiceOrder(serviceOrderDto);
            return new Response<Integer>(0, id);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    private Response<Integer> updateOne(ServiceOrderDTO serviceOrderDto, String type, Integer peopleNumber,
                                        String peopleType, String peopleRemarks, String serviceId, String schoolId, String urgentState,
                                        String isSettle, String isDepositUser, String subagencyId, String isPay, String receiveTypeId,
                                        String receiveDate, String receivable, String discount, String received, Integer installment,
                                        String paymentVoucherImageUrl1, String paymentVoucherImageUrl2, String paymentVoucherImageUrl3,
                                        String paymentVoucherImageUrl4, String paymentVoucherImageUrl5, String invoiceVoucherImageUrl1,
                                        String invoiceVoucherImageUrl2, String invoiceVoucherImageUrl3, String invoiceVoucherImageUrl4,
                                        String invoiceVoucherImageUrl5, String kjPaymentImageUrl1, String kjPaymentImageUrl2,
                                        String lowPriceImageUrl, String perAmount, String amount, String expectAmount, String currency,
                                        String exchangeRate, String gst, String deductGst, String bonus, String userId, String applicantId,
                                        String applicantBirthday, List<ServiceOrderApplicantDTO> serviceOrderApplicantList, String maraId,
                                        String adviserId, String officialId, String remarks, String closedReason, String information,
                                        String isHistory, String nutCloud, String serviceAssessId, String assessmentInstitution, String verifyCode, String refNo,
                                        Integer courseId, Integer schoolInstitutionLocationId, String institutionTradingName, Integer bindingOrderId,
                                        String expectTimeEnrollment,Boolean isApplyVisa,String visaNumber, String insuranceCompany, String hasInsurance,
                                        String isTransfer, String transferRemarks, String servicePackageIds, String offerUrl,
                                        String offerType, String officialData, String scoreOptions, String scoreState, String scoreMark, String eoiType, String isCOE, String zeroScoreOptions, Integer recommendAdviserId) {
        try {
            if (StringUtil.isNotEmpty(type))
                serviceOrderDto.setType(type);
            if (peopleNumber != null && peopleNumber > 0)
                serviceOrderDto.setPeopleNumber(peopleNumber);
            if (StringUtil.isNotEmpty(peopleType))
                serviceOrderDto.setPeopleType(peopleType);
            if (StringUtil.isNotEmpty(peopleRemarks))
                serviceOrderDto.setPeopleRemarks(peopleRemarks);
            if (StringUtil.isNotEmpty(serviceId))
                serviceOrderDto.setServiceId(StringUtil.toInt(serviceId));
            if (StringUtil.isNotEmpty(schoolId))
                serviceOrderDto.setSchoolId(StringUtil.toInt(schoolId));
            serviceOrderDto.setUrgentState(urgentState);
            if (isSettle != null)
                serviceOrderDto.setSettle("true".equalsIgnoreCase(isSettle));
            if (isDepositUser != null)
                serviceOrderDto.setDepositUser("true".equalsIgnoreCase(isDepositUser));
            if (StringUtil.isNotEmpty(subagencyId))
                serviceOrderDto.setSubagencyId(StringUtil.toInt(subagencyId));
            if (isPay != null)
                serviceOrderDto.setPay("true".equalsIgnoreCase(isPay));
            if (StringUtil.isNotEmpty(receiveTypeId))
                serviceOrderDto.setReceiveTypeId(StringUtil.toInt(receiveTypeId));
            if (StringUtil.isNotEmpty(receiveDate))
                serviceOrderDto.setReceiveDate(new Date(Long.parseLong(receiveDate)));
            if (StringUtil.isNotEmpty(receivable))
                serviceOrderDto.setReceivable(Double.parseDouble(receivable));
            if (StringUtil.isNotEmpty(discount))
                serviceOrderDto.setDiscount(Double.parseDouble(discount));
            if (StringUtil.isNotEmpty(received))
                serviceOrderDto.setReceived(Double.parseDouble(received));
            if (installment != null && installment > 0)
                serviceOrderDto.setInstallment(installment);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl1))
                serviceOrderDto.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
            // else if (serviceOrderDto.isPay())
            // return new Response<Integer>(1, "必须上传支付凭证!", 0);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl2))
                serviceOrderDto.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl3))
                serviceOrderDto.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl4))
                serviceOrderDto.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl5))
                serviceOrderDto.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
            if (StringUtil.isNotEmpty(invoiceVoucherImageUrl1))
                serviceOrderDto.setInvoiceVoucherImageUrl1(invoiceVoucherImageUrl1);
            if (StringUtil.isNotEmpty(invoiceVoucherImageUrl2))
                serviceOrderDto.setInvoiceVoucherImageUrl2(invoiceVoucherImageUrl2);
            if (StringUtil.isNotEmpty(invoiceVoucherImageUrl3))
                serviceOrderDto.setInvoiceVoucherImageUrl3(invoiceVoucherImageUrl3);
            if (StringUtil.isNotEmpty(invoiceVoucherImageUrl4))
                serviceOrderDto.setInvoiceVoucherImageUrl4(invoiceVoucherImageUrl4);
            if (StringUtil.isNotEmpty(invoiceVoucherImageUrl5))
                serviceOrderDto.setInvoiceVoucherImageUrl5(invoiceVoucherImageUrl5);
            if (StringUtil.isNotEmpty(kjPaymentImageUrl1))
                serviceOrderDto.setKjPaymentImageUrl1(kjPaymentImageUrl1);
            if (StringUtil.isNotEmpty(kjPaymentImageUrl2))
                serviceOrderDto.setKjPaymentImageUrl2(kjPaymentImageUrl2);
            // if (serviceOrderDto.isSettle() &&
            // "RECEIVED".equalsIgnoreCase(serviceOrderDto.getState())){
            // if (StringUtil.isBlank(invoiceVoucherImageUrl1) ||
            // StringUtil.isBlank(invoiceVoucherImageUrl2)
            // || StringUtil.isBlank(invoiceVoucherImageUrl3) ||
            // StringUtil.isBlank(invoiceVoucherImageUrl4)
            // || StringUtil.isBlank(invoiceVoucherImageUrl5))
            // return new Response<Integer>(1, "提前扣拥必须上传发票凭证!", 0);
            // if (StringUtil.isBlank(officialPaymentImageUrl1) ||
            // StringUtil.isBlank(officialPaymentImageUrl2))
            // return new Response<Integer>(1, "文案需要上传转账凭证!", 0);
            // }
            if (StringUtil.isNotEmpty(lowPriceImageUrl))
                serviceOrderDto.setLowPriceImageUrl(lowPriceImageUrl);
            if (StringUtil.isNotEmpty(perAmount))
                serviceOrderDto.setPerAmount(Double.parseDouble(perAmount));
            if (StringUtil.isNotEmpty(amount))
                serviceOrderDto.setAmount(Double.parseDouble(amount));
            if (StringUtil.isNotEmpty(expectAmount))
                serviceOrderDto.setExpectAmount(Double.parseDouble(expectAmount));
            if (StringUtil.isNotEmpty(currency))
                serviceOrderDto.setCurrency(currency);
            if (StringUtil.isNotEmpty(exchangeRate))
                serviceOrderDto.setExchangeRate(Double.parseDouble(exchangeRate));
            if (StringUtil.isNotEmpty(gst))
                serviceOrderDto.setGst(Double.parseDouble(gst));
            if (StringUtil.isNotEmpty(deductGst))
                serviceOrderDto.setDeductGst(Double.parseDouble(deductGst));
            if (StringUtil.isNotEmpty(bonus))
                serviceOrderDto.setBonus(Double.parseDouble(bonus));
            if (StringUtil.isNotEmpty(userId))
                serviceOrderDto.setUserId(StringUtil.toInt(userId));
            if (StringUtil.isEmpty(servicePackageIds) && StringUtil.isNotEmpty(applicantId)) {
                serviceOrderDto.setApplicantId(StringUtil.toInt(applicantId));
            }
            if (StringUtil.isNotEmpty(maraId) && !"0".equals(maraId))
                serviceOrderDto.setMaraId(StringUtil.toInt(maraId));
            if (recommendAdviserId != null)
                serviceOrderDto.setRecommendAdviserId(recommendAdviserId);
//            if (StringUtil.isNotEmpty(adviserId))
//                serviceOrderDto.setAdviserId(StringUtil.toInt(adviserId));
            int officialId1 = serviceOrderDto.getOfficialId();
            if (StringUtil.isNotEmpty(officialId) && !"0".equals(officialId)) {
                serviceOrderDto.setOfficialId(StringUtil.toInt(officialId));
            }
            if (StringUtil.isNotEmpty(remarks))
                serviceOrderDto.setRemarks(remarks);
            if (StringUtil.isNotEmpty(officialData))
                serviceOrderDto.setOfficialData(officialData);
            if (StringUtil.isNotEmpty(closedReason))
                serviceOrderDto.setClosedReason(closedReason);
            if (serviceOrderDto.getServicePackageId() > 0) {
                ServicePackageDTO servicePackageDto = servicePackageService
                        .getById(serviceOrderDto.getServicePackageId());
                if (servicePackageDto == null)
                    return new Response<Integer>(1, "服务包不存在:" + serviceOrderDto.getServicePackageId(), 0);
                // if (serviceOrderDto.getOfficialId() <= 0 &&
                // "SIV".equalsIgnoreCase(serviceOrderDto.getType()))
//				if (StringUtil.isEmpty(officialId)
//						&& ("SIV".equalsIgnoreCase(serviceOrderDto.getType()) || serviceOrderDto.getParentId() > 0))
//					return new Response<Integer>(1, "必须选择文案.", 0);
                // if (serviceOrderDto.getMaraId() <= 0 &&
                // "SIV".equalsIgnoreCase(serviceOrderDto.getType())
//				if (StringUtil.isEmpty(maraId)
//						&& ("SIV".equalsIgnoreCase(serviceOrderDto.getType()) || serviceOrderDto.getParentId() > 0)
//						&& !"EOI".equalsIgnoreCase(servicePackageDto.getType()))
//					return new Response<Integer>(1, "必须选择Mara.", 0);
            }
            if (StringUtil.isNotEmpty(information))
                serviceOrderDto.setInformation(information);
            serviceOrderDto.setHistory(isHistory != null && "true".equalsIgnoreCase(isHistory));
            if (StringUtil.isNotEmpty(nutCloud))
                serviceOrderDto.setNutCloud(nutCloud);
            if (assessmentInstitution != null)
                serviceOrderDto.setAssessmentInstitution(assessmentInstitution.trim());
            if (StringUtil.isNotEmpty(serviceAssessId)) {
                serviceOrderDto.setServiceAssessId(serviceAssessId);
            } else
                serviceOrderDto.setServiceAssessId(null);
            if (StringUtil.isNotEmpty(verifyCode))
                serviceOrderDto.setVerifyCode(verifyCode.replace("$", "").replace("#", "").replace(" ", ""));
            if (StringUtil.isNotEmpty(refNo))
                serviceOrderDto.setRefNo(refNo);
            if (courseId != null && courseId > 0)
                serviceOrderDto.setCourseId(courseId);
            if (schoolInstitutionLocationId != null && schoolInstitutionLocationId > 0)
                serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId);
            if (StringUtil.isNotEmpty(institutionTradingName))
                serviceOrderDto.setInstitutionTradingName(institutionTradingName);
            if (bindingOrderId != null) {
                serviceOrderDto.setBindingOrder(bindingOrderId);
            }
            if (expectTimeEnrollment != null) {
                serviceOrderDto.setExpectTimeEnrollment(expectTimeEnrollment);
            }
            if (isApplyVisa != null) {
                serviceOrderDto.setIsApplyVisa(isApplyVisa);
            }
            if (StringUtil.isNotEmpty(visaNumber)) {
                serviceOrderDto.setVisaNumber(visaNumber);
            }
            if (StringUtil.isNotEmpty(offerUrl)) {
                serviceOrderDto.setOfferUrl(offerUrl);
            }
            if (StringUtil.isNotEmpty(offerType)) {
                serviceOrderDto.setOfferType(offerType);
            }
            if (StringUtil.isNotEmpty(scoreOptions)) {
                serviceOrderDto.setScoreOptions(scoreOptions);
            }
            if (StringUtil.isNotEmpty(zeroScoreOptions)) {
                serviceOrderDto.setZeroScoreOptions(zeroScoreOptions);
            }
            if (StringUtil.isNotEmpty(scoreState)) {
                serviceOrderDto.setScoreState(scoreState);
            }
            if (StringUtil.isNotEmpty(scoreMark)) {
                serviceOrderDto.setScoreMark(scoreMark);
            }
            if (StringUtil.isNotEmpty(isCOE)) {
                serviceOrderDto.setIsCOE(isCOE);
            } else {
                serviceOrderDto.setIsCOE(null);
            }
            if (StringUtil.isNotEmpty(eoiType)) {
                serviceOrderDto.setEoiType(eoiType);
            }
            ServiceDTO serviceDTO = new ServiceDTO();
            // 普通签证修改为600和870类父子订单签证
            if (StringUtil.isNotEmpty(serviceId)) {
                serviceDTO = serviceService.getServiceById(Integer.parseInt(serviceId));
            }
            // 是否购买保险
            if (StringUtil.isNotEmpty(hasInsurance)) {
                serviceOrderDto.setIsInsuranceCompany(hasInsurance);
            }
            // 保存保险公司和订单中间表
            if (StringUtil.isNotEmpty(insuranceCompany)) {
                ServiceOrderInsuranceDO serviceOrderInsuranceDO = insuranceCompanyDAO.listServiceOrderInsuranceDOByServiceOrderId(serviceOrderDto.getId());
                if (ObjectUtil.isNull(serviceOrderInsuranceDO)) {
                    insuranceCompanyDAO.addSserviceOrderInsurance(serviceOrderDto.getId(), Integer.valueOf(insuranceCompany));
                }
            }
            double received1 = serviceOrderDto.getReceived();
            serviceOrderDto.setReceivable(received1);
            serviceOrderDto.setAmount(received1);
            if ("CNY".equalsIgnoreCase(currency)) {
                serviceOrderDto.setGst(received1 / serviceOrderDto.getExchangeRate() / 11);
                serviceOrderDto.setDeductGst(received1 / serviceOrderDto.getExchangeRate() - serviceOrderDto.getGst());
                serviceOrderDto.setExpectAmount(received1 / serviceOrderDto.getExchangeRate());
            } else {
                serviceOrderDto.setGst(received1 / 11);
                serviceOrderDto.setDeductGst(received1  / 1.1);
                serviceOrderDto.setExpectAmount(received1);
            }
            serviceOrderDto.setPerAmount(received1);
            // 中转订单创建中转文案佣金订单
            if ("1".equalsIgnoreCase(isTransfer)) {
                OfficialDTO officialById = officialService.getOfficialById(officialId1);
                if (!"RESIGN".equalsIgnoreCase(officialById.getWorkState())) {
                    return new Response<Integer>(1, "被迁移文案不是离职状态");
                }
                ServicePackagePriceV2DTO servicePackagePriceV2DTO = closeJugdNew(serviceOrderDto.getOfficialId(), servicePackagePriceService.getServicePackagePriceByServiceId(serviceOrderDto.getServiceId()));
                List<VisaDTO> visaDTOS = visaService.listVisaByServiceOrderId(serviceOrderDto.getId());
                double amountTransfer = visaDTOS.stream().mapToDouble(VisaDTO::getAmount).sum();
                serviceOrderDto.setTransferRemarks(transferRemarks);
                ServiceDTO serviceById = serviceService.getServiceById(serviceOrderDto.getServiceId());
                if (serviceById.isLongTime()) {
                    VisaOfficialDO visaOfficialDO = new VisaOfficialDO();
                    VisaOfficialDO visaOfficialDO1 = new VisaOfficialDO();
                    visaOfficialDO = visaOfficialService.getByServiceOrderIdOne(serviceOrderDto.getId());
                    visaOfficialDO.setInstallmentNum(2);
                    visaOfficialDO.setInstallment(2);
                    visaOfficialDO.setKjApprovalDate(null);

                    visaOfficialDO.setPerAmount(amountTransfer * 0.2);
                    visaOfficialDO1.setPerAmount(amountTransfer - visaOfficialDO.getPerAmount());

                    visaOfficialDO1.setPredictCommissionAmount(visaOfficialDO.getPredictCommissionAmount());
                    visaOfficialDO.setCommissionAmount(amountTransfer * 0.2 / 1.1);
                    visaOfficialDO.setPredictCommissionAmount(visaOfficialDO.getCommissionAmount());
                    visaOfficialDO.setPredictCommission(amountTransfer / 1.1 * 0.2 * servicePackagePriceV2DTO.getRate() / 100);
                    visaOfficialDO.setPredictCommissionCNY(visaOfficialDO.getPredictCommission() * visaOfficialDO.getExchangeRate());
                    visaOfficialDO.setOfficialId(Integer.parseInt(officialId));
                    visaOfficialDO1.setId(visaOfficialDO.getId());
                    visaOfficialDO1.setCommissionState("YJY");
                    visaOfficialDO1.setInstallmentNum(1);
                    visaOfficialDO1.setInstallment(2);
                    visaOfficialDO1.setExchangeRate(visaOfficialDO.getExchangeRate());
                    visaOfficialService.addVisaTmp(visaOfficialDO);
                    visaOfficialService.visaServiceupdateHandlingDate(visaOfficialDO.getId(), visaOfficialDO.getHandlingDate());
                    visaOfficialService.visaServiceupdateVisaOfficial(visaOfficialDO1);
                }
            }

            if (("600".equals(serviceDTO.getCode()) || "870".equals(serviceDTO.getCode())) && bindingOrderId == null) {
                if (serviceOrderApplicantList != null && serviceOrderApplicantList.size() > 1) {
                    // 创建主订单
                    serviceOrderDto.setApplicantId(0);
                    serviceOrderDto.setApplicantParentId(0);
                    List<ServiceOrderApplicantDTO> serviceOrderApplicantDTOS = serviceOrderApplicantService.listServiceOrderApplicant(serviceOrderDto.getId(), serviceOrderDto.getApplicantId());
                    serviceOrderService.updateServiceOrder(serviceOrderDto);
                    // 父订单id
                    int parentOrderId = serviceOrderDto.getId();
                    for (ServiceOrderApplicantDTO e : serviceOrderApplicantDTOS) {
                        serviceOrderApplicantService.deleteServiceOrderApplicant(e.getId());
                    }
                    for (ServiceOrderApplicantDTO e : serviceOrderApplicantList) {
                        e.setServiceOrderId(parentOrderId);
                        serviceOrderApplicantService.addServiceOrderApplicant(e);
                        serviceOrderDto.setApplicantParentId(parentOrderId);
                        serviceOrderDto.setApplicantId(e.getApplicantId());
                        int serviceOrderId = serviceOrderService.addServiceOrder(serviceOrderDto);
                        e.setServiceOrderId(serviceOrderId);
                        serviceOrderApplicantService.addServiceOrderApplicant(e);
                    }
                    return new Response<Integer>(0, "修改成功");
                }
            }

            if (serviceOrderApplicantList != null && serviceOrderApplicantList.size() > 0) {
                for (ServiceOrderApplicantDTO serviceOrderApplicantDto : serviceOrderApplicantList) {
                    serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                    if (serviceOrderApplicantService.updateServiceOrderApplicant(serviceOrderApplicantDto) <= 0)
                        LOG.warn("申请人信息修改失败! (serviceOrderApplicantDto:" + serviceOrderApplicantDto + ")");
                    else
                        LOG.warn("申请人信息修改成功. (serviceOrderApplicantDto:" + serviceOrderApplicantDto + ")");
                }
                if (serviceOrderApplicantList.get(0) != null && StringUtil.isEmpty(applicantId))
                    serviceOrderDto.setApplicantId(serviceOrderApplicantList.get(0).getApplicantId());
            }

            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            if (i > 0) {
                // 如果修改为eoi父订单eoi类型，同步修改子订单
                if (serviceOrderDto.getEoiType() != null && serviceOrderDto.getApplicantParentId() == 0) {
                    List<ServiceOrderDTO> ziServiceOrderById = serviceOrderService.getZiServiceOrderById(serviceOrderDto.getId());
                    for (ServiceOrderDTO serviceOrderDTO : ziServiceOrderById) {
                        serviceOrderDTO.setEoiType(serviceOrderDto.getEoiType());
                        serviceOrderService.updateServiceOrder(serviceOrderDTO);
                    }
                }
                if (officialId != null &&!String.valueOf(officialId1).equals(officialId)) {
                    int v = cloudDiskService.updateofficialId(officialId1,Integer.valueOf(officialId));
                }
                if ("OVST".equalsIgnoreCase(serviceOrderDto.getType()) && (courseId != null || schoolInstitutionLocationId != null)) {
                    commissionOrderService.updateCourseForService(serviceOrderDto.getId(), courseId, schoolInstitutionLocationId);
                }
                ApplicantDTO applicantDto = serviceOrderDto.getApplicant();
                if (applicantDto != null && applicantBirthday != null) {
                    applicantDto.setBirthday(new Date(Long.parseLong(applicantBirthday)));
                    if (applicantService.update(applicantDto) <= 0)
                        LOG.error("申请人生日修改失败! (serviceOrderId:" + serviceOrderDto.getId() + ", applicantId:"
                                + applicantDto.getId() + ", applicantBirthday:" + applicantDto.getBirthday() + ")");
                    else
                        LOG.info("申请人生日修改成功. (serviceOrderId:" + serviceOrderDto.getId() + ", applicantId:"
                                + applicantDto.getId() + ", applicantBirthday:" + applicantDto.getBirthday() + ")");
                }
                return new Response<Integer>(0, i);
            } else if (i == -1) {
                return new Response<Integer>(1, "当前订单可分配额度不足，请选择其他订单绑定", 0);
            } else {
                return new Response<Integer>(1, "修改失败.", 0);
            }
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/updateVoucherImageUrl", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateVoucherImageUrl(@RequestParam(value = "id") int id,
                                                   @RequestParam(value = "coePaymentVoucherImageUrl1", required = false) String coePaymentVoucherImageUrl1,
                                                   @RequestParam(value = "coePaymentVoucherImageUrl2", required = false) String coePaymentVoucherImageUrl2,
                                                   @RequestParam(value = "coePaymentVoucherImageUrl3", required = false) String coePaymentVoucherImageUrl3,
                                                   @RequestParam(value = "coePaymentVoucherImageUrl4", required = false) String coePaymentVoucherImageUrl4,
                                                   @RequestParam(value = "coePaymentVoucherImageUrl5", required = false) String coePaymentVoucherImageUrl5,
                                                   @RequestParam(value = "visaVoucherImageUrl", required = false) String visaVoucherImageUrl,
                                                   HttpServletRequest request, HttpServletResponse response) {
//		if (getOfficialAdminId(request) != null)
//			return new Response<Integer>(1, "文案管理员不可操作服务订单.", 0);
        try {
            super.setPostHeader(response);
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null)
                if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                        && !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())))
                    return new Response<Integer>(1, "仅限文案修改.", null);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
//			if (getOfficialAdminId(request) != null && serviceOrderDto.getOfficialId() != getOfficialId(request))
//				return new Response<Integer>(1, "(文案管理员" + getOfficialId(request) + ")只能操作自己的服务订单,不可操作(文案"
//						+ serviceOrderDto.getOfficialId() + ")服务订单.", 0);
            if (StringUtil.isNotEmpty(coePaymentVoucherImageUrl1))
                serviceOrderDto.setCoePaymentVoucherImageUrl1(coePaymentVoucherImageUrl1);
            if (StringUtil.isNotEmpty(coePaymentVoucherImageUrl2))
                serviceOrderDto.setCoePaymentVoucherImageUrl2(coePaymentVoucherImageUrl2);
            if (StringUtil.isNotEmpty(coePaymentVoucherImageUrl3))
                serviceOrderDto.setCoePaymentVoucherImageUrl3(coePaymentVoucherImageUrl3);
            if (StringUtil.isNotEmpty(coePaymentVoucherImageUrl4))
                serviceOrderDto.setCoePaymentVoucherImageUrl4(coePaymentVoucherImageUrl4);
            if (StringUtil.isNotEmpty(coePaymentVoucherImageUrl5))
                serviceOrderDto.setCoePaymentVoucherImageUrl5(coePaymentVoucherImageUrl5);
            if (StringUtil.isNotEmpty(visaVoucherImageUrl))
                serviceOrderDto.setVisaVoucherImageUrl(visaVoucherImageUrl);
            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            if (i > 0) {
                return new Response<Integer>(0, i);
            } else {
                return new Response<Integer>(1, "修改失败.", 0);
            }
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/updateRemarks", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateRemarks(@RequestParam(value = "id") int id,
                                           @RequestParam(value = "remarks", required = false) String remarks, HttpServletRequest request,
                                           HttpServletResponse response) {
//		if (getOfficialAdminId(request) != null)
//			return new Response<Integer>(1, "文案管理员不可操作服务订单.", 0);
        try {
            super.setPostHeader(response);
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null)
                if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                        && !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())))
                    return new Response<Integer>(1, "仅限文案修改.", null);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
//			if (getOfficialAdminId(request) != null && serviceOrderDto.getOfficialId() != getOfficialId(request))
//				return new Response<Integer>(1, "(文案管理员" + getOfficialId(request) + ")只能操作自己的服务订单,不可操作(文案"
//						+ serviceOrderDto.getOfficialId() + ")服务订单.", 0);
            if (StringUtil.isNotEmpty(remarks))
                serviceOrderDto.setRemarks(remarks);
            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            return i > 0 ? new Response<Integer>(0, i) : new Response<Integer>(1, "修改失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/updateRealPeopleNumber", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateRealPeopleNumber(@RequestParam(value = "id") int id,
                                                    @RequestParam(value = "realPeopleNumber", required = false) Integer realPeopleNumber,
                                                    HttpServletRequest request, HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null)
                if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                        && !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())))
                    return new Response<Integer>(1, "仅限文案修改.", null);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            serviceOrderDto
                    .setRealPeopleNumber(realPeopleNumber != null && realPeopleNumber > 0 ? realPeopleNumber : 1);
            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            return i > 0 ? new Response<Integer>(0, i) : new Response<Integer>(1, "修改失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/updateOfficial", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateOfficial(@RequestParam(value = "id") int id,
                                            @RequestParam(value = "officialId") Integer officialId, HttpServletRequest request,
                                            HttpServletResponse response) {
        if (getOfficialAdminId(request) == null)
            return new Response<Integer>(1, "仅限文案管理员操作.", 0);
        try {
            super.setPostHeader(response);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            serviceOrderDto.setOfficialId(officialId);
            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            return i > 0 ? new Response<Integer>(0, i) : new Response<Integer>(1, "修改失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        }
    }

    /**
     * 更新服务订单已提交申请时间,readcommitted_date字段
     *
     * @param id
     * @param readcommittedDate
     * @param request
     * @param response
     * @return
     */
    @RequestMapping(value = "/updateReadcommittedDate", method = RequestMethod.POST)
    @ResponseBody
    @Transactional(rollbackFor = ServiceException.class)
    public Response<Integer> updateReadcommittedDate(@RequestParam(value = "id") int id,
                                                     @RequestParam(value = "readcommittedDate") String readcommittedDate, HttpServletRequest request,
                                                     HttpServletResponse response) {
        if (getOfficialAdminId(request) == null)
            return new Response<Integer>(1, "仅限文案管理员操作.", 0);
        try {
            super.setPostHeader(response);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                return new Response<Integer>(1, "服务订单不存在,修改失败.", 0);
            ServiceOrderReadcommittedDateDO serviceOrderReadcommittedDateDO = new ServiceOrderReadcommittedDateDO();
            serviceOrderReadcommittedDateDO.setServiceOrderId(serviceOrderDto.getId());
            serviceOrderReadcommittedDateDO.setHistoryDate(serviceOrderDto.getReadcommittedDate());
            serviceOrderDto.setReadcommittedDate(sdf.parse(readcommittedDate));
            int i = serviceOrderService.updateServiceOrder(serviceOrderDto);
            if (i > 0) {
                serviceOrderReadcommittedDateService.add(serviceOrderReadcommittedDateDO);
                return new Response<Integer>(0, i);
            }
            return new Response<Integer>(1, "修改失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), null);
        } catch (ParseException e) {
            e.printStackTrace();
            return new Response<Integer>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/count", method = RequestMethod.GET)
    @ResponseBody
    @Deprecated
    public Response<Integer> countServiceOrder(@RequestParam(value = "id", required = false) Integer id,
                                               @RequestParam(value = "type", required = false) String type,
                                               @RequestParam(value = "state", required = false) String state,
                                               @RequestParam(value = "auditingState", required = false) String auditingState,
                                               @RequestParam(value = "reviewState", required = false) String reviewState,
                                               @RequestParam(value = "urgentState", required = false) String urgentState,
                                               @RequestParam(value = "startMaraApprovalDate", required = false) String startMaraApprovalDate,
                                               @RequestParam(value = "endMaraApprovalDate", required = false) String endMaraApprovalDate,
                                               @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                                               @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                                               @RequestParam(value = "startReadcommittedDate", required = false) String startReadcommittedDate,
                                               @RequestParam(value = "endReadcommittedDate", required = false) String endReadcommittedDate,
                                               @RequestParam(value = "startFinishDate", required = false) String startFinishDate,
                                               @RequestParam(value = "endFinishDate", required = false) String endFinishDate,
                                               @RequestParam(value = "regionId", required = false) Integer regionId,
                                               @RequestParam(value = "userId", required = false) Integer userId,
                                               @RequestParam(value = "userName", required = false) String userName,
                                               @RequestParam(value = "applicantName", required = false) String applicantName,
                                               @RequestParam(value = "maraId", required = false) Integer maraId,
                                               @RequestParam(value = "adviserId", required = false) Integer adviserId,
                                               @RequestParam(value = "officialId", required = false) Integer officialId,
                                               @RequestParam(value = "officialTagId", required = false) Integer officialTagId,
                                               @RequestParam(value = "isNotApproved", required = false) Boolean isNotApproved,
                                               @RequestParam(value = "serviceId", required = false) Integer serviceId,
                                               @RequestParam(value = "servicePackageId", required = false) Integer servicePackageId,
                                               @RequestParam(value = "schoolId", required = false) Integer schoolId, HttpServletRequest request,
                                               HttpServletResponse response) {

        String excludeState = null;
        List<String> stateList = null;
        if (state != null && !"".equals(state))
            stateList = new ArrayList<>(Arrays.asList(state.split(",")));
        List<String> reviewStateList = null;
        if (reviewState != null && !"".equals(reviewState))
            reviewStateList = new ArrayList<>(Arrays.asList(reviewState.split(",")));
        Integer newMaraId = getMaraId(request);
        if (newMaraId != null) {
            maraId = newMaraId;
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
            reviewStateList = new ArrayList<>();
            reviewStateList.add(ServiceOrderReviewStateEnum.ADVISER.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.MARA.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.OFFICIAL.toString());
        }
        Integer newOfficialId = getOfficialId(request);
        if (newOfficialId != null) {
            if (getOfficialAdminId(request) == null)
                officialId = newOfficialId; // 非文案管理员就只显示自己的单子
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
        }

        List<Integer> regionIdList = null;
        if (regionId != null && regionId > 0)
            regionIdList = ListUtil.buildArrayList(regionId);

        try {
            super.setGetHeader(response);

            // 处理顾问管理员
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null && "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && adminUserLoginInfo.getRegionId() != null && adminUserLoginInfo.getRegionId() > 0) {
                List<RegionDTO> regionList = regionService.listRegion(adminUserLoginInfo.getRegionId());
                regionIdList = ListUtil.buildArrayList(adminUserLoginInfo.getRegionId());
                for (RegionDTO region : regionList)
                    regionIdList.add(region.getId());
            } else {
                Integer newAdviserId = getAdviserId(request);
                if (newAdviserId != null)
                    adviserId = newAdviserId;
                if (adminUserLoginInfo == null)
                    return new Response<Integer>(0, "No permission !", 0);
            }

            if (id != null && id > 0) {
                if (serviceOrderService.getServiceOrderById(id) != null)
                    return new Response<Integer>(0, 1);
                else
                    return new Response<Integer>(0, 0);
            }

            return new Response<Integer>(0, serviceOrderService.countServiceOrder(type, null, excludeState, stateList,
                    auditingState, reviewStateList, urgentState, startMaraApprovalDate, endMaraApprovalDate,
                    startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate, endReadcommittedDate, startFinishDate, endFinishDate,
                    regionIdList, null, userId, userName, applicantName, maraId, adviserId, officialId, officialTagId, 0, 0,
                    isNotApproved != null ? isNotApproved : false, serviceId, servicePackageId, schoolId, null, null, null, null, null, null, null, null));
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/list", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse<List<ServiceOrderDTO>> listServiceOrder(
            @RequestParam(value = "id", required = false) Integer id,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "auditingState", required = false) String auditingState,
            @RequestParam(value = "reviewState", required = false) String reviewState,
            @RequestParam(value = "urgentState", required = false) String urgentState,
            @RequestParam(value = "startMaraApprovalDate", required = false) String startMaraApprovalDate,
            @RequestParam(value = "endMaraApprovalDate", required = false) String endMaraApprovalDate,
            @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
            @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
            @RequestParam(value = "startReadcommittedDate", required = false) String startReadcommittedDate,
            @RequestParam(value = "endReadcommittedDate", required = false) String endReadcommittedDate,
            @RequestParam(value = "startFinishDate", required = false) String startFinishDate,
            @RequestParam(value = "endFinishDate", required = false) String endFinishDate,
            @RequestParam(value = "adviserRegionId", required = false) Integer adviserRegionId,
            @RequestParam(value = "officialRegionId", required = false) Integer officialRegionId,
            @RequestParam(value = "userId", required = false) Integer userId,
            @RequestParam(value = "userName", required = false) String userName,
            @RequestParam(value = "applicantName", required = false) String applicantName,
            @RequestParam(value = "maraId", required = false) Integer maraId,
            @RequestParam(value = "adviserId", required = false) Integer adviserId,
            @RequestParam(value = "officialId", required = false) Integer officialId,
            @RequestParam(value = "officialTagId", required = false) Integer officialTagId,
            @RequestParam(value = "isNotApproved", required = false) Boolean isNotApproved,
            @RequestParam(value = "serviceId", required = false) Integer serviceId,
            @RequestParam(value = "servicePackageId", required = false) Integer servicePackageId,
            @RequestParam(value = "schoolId", required = false) Integer schoolId,
            @RequestParam(value = "isSettle", required = false) Boolean isSettle,
            @RequestParam(value = "bindingList", required = false) Boolean bindingList,
            @RequestParam(value = "courseId", required = false) Integer courseId,
            @RequestParam(value = "tradingName", required = false) String tradingName,
            @RequestParam(value = "schoolLocation", required = false) Integer schoolLocation,
            @RequestParam(value = "pageNum") int pageNum, @RequestParam(value = "pageSize") int pageSize,
            @RequestParam(value = "sorter", required = false) String sorter, HttpServletRequest request,
            HttpServletResponse response) {
        List<String> excludeTypeList = null;
        String excludeState = null;
        List<String> stateList = null;
        if (state != null && !"".equals(state))
            stateList = new ArrayList<>(Arrays.asList(state.split(",")));
        List<String> reviewStateList = null;
        if (reviewState != null && !"".equals(reviewState))
            reviewStateList = new ArrayList<>(Arrays.asList(reviewState.split(",")));
        Integer newMaraId = getMaraId(request);
        // 该 Mara 的数据查询范围与超级管理员一致，跳过 Mara/文案/顾问的区域与状态收窄
        boolean superAdminScopeMara = isSuperAdminScopeMara(newMaraId);
        if (newMaraId != null && !superAdminScopeMara) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            maraId = newMaraId;
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
            if (stateList == null)
                stateList = ListUtil.buildArrayList("WAIT", "FINISH", "APPLY", "COMPLETE", "CLOSE");
//			reviewStateList = new ArrayList<>();
//			reviewStateList.add(ServiceOrderReviewStateEnum.ADVISER.toString());
//			reviewStateList.add(ServiceOrderReviewStateEnum.MARA.toString());
//			reviewStateList.add(ServiceOrderReviewStateEnum.OFFICIAL.toString());
        }
        Integer newOfficialId = getOfficialId(request);
        if (newOfficialId != null && !superAdminScopeMara) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            if (getOfficialAdminId(request) == null)
                officialId = newOfficialId; // 非文案管理员就只显示自己的单子
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
        }

        List<Integer> adviserRegionIdList = null;
        if (adviserRegionId != null && adviserRegionId > 0)
            adviserRegionIdList = ListUtil.buildArrayList(adviserRegionId);

        List<Integer> officialRegionIdList = null;
        if (officialRegionId != null && officialRegionId > 0)
            officialRegionIdList = ListUtil.buildArrayList(officialRegionId);

        Sorter _sorter = null;
        if (sorter != null)
            _sorter = JSON.parseObject(sorter.replace("adviser,name", "adviserName"), Sorter.class);

        try {
            super.setGetHeader(response);
            // 处理顾问管理员
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (!superAdminScopeMara && adminUserLoginInfo != null
                    && "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && adminUserLoginInfo.getRegionId() != null && adminUserLoginInfo.getRegionId() > 0) {
                List<RegionDTO> regionList = regionService.listRegion(adminUserLoginInfo.getRegionId());
                adviserRegionIdList = ListUtil.buildArrayList(adminUserLoginInfo.getRegionId());
                for (RegionDTO region : regionList) {
                    adviserRegionIdList.add(region.getId());
                }
                if (bindingList != null && bindingList) {
                    adviserRegionIdList.clear();
                    adviserRegionIdList.add(adminUserLoginInfo.getRegionId());
                }
            } else {
                if (!superAdminScopeMara) {
                    Integer newAdviserId = getAdviserId(request);
                    if (newAdviserId != null)
                        adviserId = newAdviserId;
                }
                if (adminUserLoginInfo == null)
                    return new ListResponse<List<ServiceOrderDTO>>(false, pageSize, 0, null, "No permission !");
            }

            if (id != null && id > 0) {
                List<ServiceOrderDTO> list = new ArrayList<ServiceOrderDTO>();
                ServiceOrderDTO serviceOrder = serviceOrderManageService.getServiceOrderById(id);
                boolean superAdminQueryScope = Boolean.TRUE.equals(isSuperAdminUser(request))
                        || isSuperAdminScopeMara(getMaraId(request));
                if ((serviceOrder != null && ((adviserId != null && serviceOrder.getAdviserId() == adviserId)
                        || (officialId != null && serviceOrder.getOfficialId() == officialId)))
                        || superAdminQueryScope || getOfficialAdminId(request) != null || getKjId(request) != null)
                    if (serviceOrder != null)
                        list.add(serviceOrder);
                /*
                 * serviceOrder.setCommissionOrderDTOList(serviceOrderService.
                 * getCommissionOrderList(id));
                 */
                serviceOrderOfferRecognitionService.attach(list);
                return new ListResponse<List<ServiceOrderDTO>>(true, pageSize, list.size(), list, "");
            }
            int total = serviceOrderManageService.countServiceOrder(type, excludeTypeList, excludeState, stateList,
                    auditingState, reviewStateList, urgentState, startMaraApprovalDate, endMaraApprovalDate,
                    startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate, endReadcommittedDate, startFinishDate, endFinishDate,
                    adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId, officialTagId, 0, 0,
                    isNotApproved != null ? isNotApproved : false, serviceId, servicePackageId, schoolId, null, isSettle, bindingList, courseId, tradingName, schoolLocation);
            List<ServiceOrderDTO> serviceOrderList = serviceOrderManageService.listServiceOrder(type, excludeTypeList,
                    excludeState, stateList, auditingState, reviewStateList, urgentState, startMaraApprovalDate,
                    endMaraApprovalDate, startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate,
                    endReadcommittedDate, startFinishDate, endFinishDate, adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId, officialId,
                    officialTagId, 0, 0, isNotApproved != null ? isNotApproved : false, pageNum, pageSize, _sorter,
                    serviceId, servicePackageId, schoolId, null, isSettle, bindingList, courseId, tradingName, schoolLocation);
            if (bindingList != null && bindingList && "OVST".equals(type)) {
                total = (int) (total - serviceOrderList.get(0).getBindingOrderCount());
            }
//                    so.setOfficialNotes(serviceOrderManageService.listOfficialRemarks(so.getId(), newOfficialId)); // 写入note
            /*
             * if (newOfficialId != null){ for (ServiceOrderDTO so : serviceOrderList) {
             * so.setCommissionOrderDTOList(serviceOrderService.getCommissionOrderList(so.
             * getId())); } }
             */
            if (serviceOrderList == null) {
                serviceOrderList = new ArrayList<>();
            }
            serviceOrderOfferRecognitionService.attach(serviceOrderList);
            return new ListResponse<List<ServiceOrderDTO>>(true, pageSize, total, serviceOrderList, "");
        } catch (ServiceException e) {
            return new ListResponse<List<ServiceOrderDTO>>(false, pageSize, 0, null, e.getMessage());
        }
    }

    @RequestMapping(value = "/get", method = RequestMethod.GET)
    @ResponseBody
    public Response<ServiceOrderDTO> getServiceOrder(@RequestParam(value = "id") int id, HttpServletRequest request,
                                                     HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            ServiceOrderDTO serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            if (serviceOrderDto == null)
                serviceOrderDto = serviceOrderManageService.getServiceOrderById(id);
            if (getAdminUserLoginInfo(request) != null && getOfficialId(request) != null)
                serviceOrderDto.setOfficialNotes(serviceOrderService.listOfficialRemarks(id, getOfficialId(request))); // 写入文案note
            serviceOrderOfferRecognitionService.attach(java.util.Collections.singletonList(serviceOrderDto));
            return new Response<ServiceOrderDTO>(0, serviceOrderDto);
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/adviserDelete", method = RequestMethod.DELETE)
    @ResponseBody
    public Response<Integer> adviserDeleteServiceOrder(@RequestParam(value = "id") int id, HttpServletRequest request,
                                                       HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            Integer newAdviserId = getAdviserId(request);
            if (newAdviserId != null) {
                ServiceOrderDTO serviceOrder = serviceOrderService.getServiceOrderById(id);
                if (ObjectUtil.isNotNull(serviceOrder) && "PENDING".equalsIgnoreCase(serviceOrder.getState())) {
//                    return new Response<Integer>(0, serviceOrderService.deleteServiceOrderById(id));
                	return new Response<Integer>(1, "删除功能暂不可用！", 0);
                } else
                    return new Response<Integer>(1,
                            StringUtil.merge("服务订单", id, "的状态为", serviceOrder.getState(), "，操作失败！"), 0);
            } else
                return new Response<Integer>(1, "当前帐号不是顾问帐号，请使用其它接口操作！", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), 0);
        }
    }

    @RequestMapping(value = "/delete", method = RequestMethod.GET)
    @ResponseBody
    public Response<Integer> deleteServiceOrder(@RequestParam(value = "ids") String ids, HttpServletResponse response) {
        super.setGetHeader(response);
        List<Integer> idList = new ArrayList<>();
        if (ids != null) {
            String[] split = ids.split(",");
            for (String s : split) {
                try {
                    idList.add(Integer.valueOf(s));
                } catch (Exception e) {
                    return new Response<Integer>(1, e.getMessage(), 0);
                }
            }
        }
        return new Response<Integer>(0, serviceOrderManageService.deleteServiceOrderById(idList));
    }

    @RequestMapping(value = "/finish", method = RequestMethod.GET)
    @ResponseBody
    public Response<Integer> finish(@RequestParam(value = "id") int id, HttpServletRequest request,
                                    HttpServletResponse response) {
        super.setPostHeader(response);
		try {
			LOG.warn(StringUtil.merge("订单", id, "更新办理完成时间."));
            return serviceOrderService.getServiceOrderById(id) != null
                    ? new Response<Integer>(0, serviceOrderService.finish(id))
                    : null;
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), -1);
        }
    }

    @RequestMapping(value = "/commission/create", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> createCommissionOrders(@RequestParam(value = "id") int id,
                                                             HttpServletRequest request,
                                                             HttpServletResponse response) {
        super.setPostHeader(response);
        AdminUserLoginInfo login = getAdminUserLoginInfo(request);
        if (login == null)
            return new Response<ServiceOrderDTO>(1, "请先登录.", null);
        if (id <= 0)
            return new Response<ServiceOrderDTO>(1, "id不正确:" + id, null);
        try {
            ServiceOrderDTO result = multiRoleServiceOrderFlow.createCommissions(id, login.getId());
            return new Response<ServiceOrderDTO>(0, "顾问佣金订单和文案佣金订单创建成功。", result);
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/approval", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> approval(@RequestParam(value = "id") int id,
                                              @RequestParam(value = "state") String state,
                                              @RequestParam(value = "subagencyId", required = false) String subagencyId,
                                              @RequestParam(value = "remarks", required = false) String remarks, HttpServletRequest request,
                                              HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            if (ReviewAdviserStateEnum.CLOSE.toString().equalsIgnoreCase(state))
                return new Response<ServiceOrderDTO>(1, "关闭操作请调用'refuse'接口.", null);
            // 获取服务订单
            ServiceOrderDTO serviceOrderDto = null;
            try {
                serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            } catch (ServiceException e) {
                return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
            }
            if (serviceOrderDto == null) {
                ServiceException se = new ServiceException("服务订单不存在:" + id);
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            if (!"OVST".equals(serviceOrderDto.getType()) && serviceOrderDto.isPay()
                    && StringUtil.isEmpty(serviceOrderDto.getPaymentVoucherImageUrl1())
                    && StringUtil.isEmpty(serviceOrderDto.getPaymentVoucherImageUrl2())) {
                ServiceException se = new ServiceException("支付凭证不能为空!");
                se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                throw se;
            }
            // 审核
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null)
                if ("SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                        || "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (ReviewAdviserStateEnum.get(state) != null)
                        if (ReviewAdviserStateEnum.REVIEW.toString().equals(state.toUpperCase())) { // 顾问审核
                            if (serviceOrderDto.getParentId() == 0 && ("SIV".equalsIgnoreCase(serviceOrderDto.getType())
                                    || "NSV".equalsIgnoreCase(serviceOrderDto.getType())
                                    || "MT".equalsIgnoreCase(serviceOrderDto.getType()))) {
                                return new Response<ServiceOrderDTO>(1, "该订单不支持审核.", serviceOrderDto);
                                // List<ServiceOrderDTO> serviceOrderList =
                                // serviceOrderService.listServiceOrder(null,
                                // null, null, null, 0, 0, 0, 0,
                                // serviceOrderDto.getId(), 0, 10);
                                // for (ServiceOrderDTO so : serviceOrderList) {
                                // if (so.getServicePackage() == null)
                                // return new Response<ServiceOrderDTO>(1,
                                // "子订单没有服务包.", so);
                                // if (so.getOfficialId() <= 0)
                                // return new Response<ServiceOrderDTO>(1,
                                // "子订单必须选择文案.", so);
                                // if (so.getMaraId() <= 0
                                // &&
                                // !"EOI".equalsIgnoreCase(so.getServicePackage().getType()))
                                // return new Response<ServiceOrderDTO>(1,
                                // "子订单必须选择Mara.", so);
                                // serviceOrderService.approval(so.getId(),
                                // adminUserLoginInfo.getId(),
                                // state.toUpperCase(), null, null, null);
                                // }
                            }
                            ServiceOrderDTO serviceOrderDTO = serviceOrderService.approval(id,
                                    adminUserLoginInfo.getId(), state.toUpperCase(), null, null, null);
                            // wxWorkService.sendMsg(serviceOrderDto.getId());
                            return new Response<ServiceOrderDTO>(0, serviceOrderDTO);
                        } else if (ReviewAdviserStateEnum.PAID.toString().equals(state.toUpperCase())) { // 顾问支付同时修改文案状态
                            serviceOrderService.finish(id);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(), state.toUpperCase(),
                                            null, ReviewOfficialStateEnum.PAID.toString(), null));
                        } else if (ReviewAdviserStateEnum.COMPLETE.toString().equals(state.toUpperCase())) { // 顾问完成同时修改文案和会计状态
                            serviceOrderService.finish(id);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(), state.toUpperCase(),
                                            null, ReviewOfficialStateEnum.COMPLETE.toString(), null));
                        } else
                            return new Response<ServiceOrderDTO>(0, serviceOrderService.approval(id,
                                    adminUserLoginInfo.getId(), state.toUpperCase(), null, null, null));
                    else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else if ("MA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (!"VISA".equalsIgnoreCase(serviceOrderDto.getType()))
                        return new Response<ServiceOrderDTO>(1, "Mara审核仅限签证服务订单!", null);
                    if (ReviewMaraStateEnum.get(state) != null
                            && ReviewMaraStateEnum.FINISH.toString().equals(state.toUpperCase())) { // Mara审核通过同时修改状态
                        serviceOrderService.updateServiceOrderRviewState(id,
                                ServiceOrderReviewStateEnum.MARA.toString());
                        return new Response<ServiceOrderDTO>(0,
                                serviceOrderService.approval(id, adminUserLoginInfo.getId(), null, state.toUpperCase(),
                                        ReviewOfficialStateEnum.REVIEW.toString(), null));
                    }
                    if (ReviewMaraStateEnum.get(state) != null
                            && !ReviewMaraStateEnum.REVIEW.toString().equals(state.toUpperCase())) // mara调用approval方法不能驳回
                        return new Response<ServiceOrderDTO>(0, serviceOrderService.approval(id,
                                adminUserLoginInfo.getId(), null, state.toUpperCase(), null, null));
                    else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else if ("WA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (ReviewOfficialStateEnum.get(state) != null
                            && !ReviewOfficialStateEnum.CLOSE.toString().equals(state.toUpperCase())) { // 文案调用approval方法不能关闭
                        if (ReviewOfficialStateEnum.FINISH.toString().equals(state.toUpperCase())) // 文案审核通过同时修改状态
                            serviceOrderService.updateServiceOrderRviewState(id,
                                    ServiceOrderReviewStateEnum.OFFICIAL.toString());
                        if (ReviewOfficialStateEnum.WAIT.toString().equals(state.toUpperCase())) { // 文案提交mara审核
                            serviceOrderService.updateServiceOrderRviewState(id,
                                    ServiceOrderReviewStateEnum.ADVISER.toString());
                            waUpdateSubagency(serviceOrderDto, subagencyId);
                            waUpdateRemarks(serviceOrderDto, remarks);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(), null,
                                            ReviewMaraStateEnum.WAIT.toString(), state.toUpperCase(), null));
                        } else if (ReviewOfficialStateEnum.APPLY.toString().equals(state.toUpperCase())) { // 文案申请同时修改顾问状态
                            // serviceOrderService.finish(id);
                            serviceOrderService.Readcommitted(id);
                            waUpdateSubagency(serviceOrderDto, subagencyId);
                            waUpdateRemarks(serviceOrderDto, remarks);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.APPLY.toString(), null, state.toUpperCase(), null));
                        } else if (ReviewOfficialStateEnum.PAID.toString().equals(state.toUpperCase())) { // 文案支付同时修改顾问状态
                            serviceOrderService.Readcommitted(id);
                            serviceOrderService.finish(id);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.PAID.toString(), null, state.toUpperCase(), null));
                        } else if (ReviewOfficialStateEnum.COMPLETE.toString().equals(state.toUpperCase())) { // 文案完成同时修改顾问和会计状态
                            // serviceOrderService.finish(id);
                            serviceOrderService.Readcommitted(id);
                            waUpdateRemarks(serviceOrderDto, remarks);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.approval(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.COMPLETE.toString(), null, state.toUpperCase(),
                                            null));
                        } else {
                            waUpdateSubagency(serviceOrderDto, subagencyId);
                            waUpdateRemarks(serviceOrderDto, remarks);
                            return new Response<ServiceOrderDTO>(0, serviceOrderService.approval(id,
                                    adminUserLoginInfo.getId(), null, null, state.toUpperCase(), null));
                        }
                    } else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else
                    return new Response<ServiceOrderDTO>(1, "该用户无审核权限!", null);
            else
                return new Response<ServiceOrderDTO>(1, "请登录!", null);
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
        }
    }

    private void waUpdateSubagency(ServiceOrderDTO serviceOrderDto, String subagencyId) throws ServiceException {
        if (StringUtil.isNotEmpty(subagencyId)) {
            serviceOrderDto.setSubagencyId(StringUtil.toInt(subagencyId));
            if (serviceOrderService.updateServiceOrder(serviceOrderDto) <= 0)
                LOG.error("文案修改失败! (subagencyId:" + subagencyId + ")");
        }
    }

    private void waUpdateRemarks(ServiceOrderDTO serviceOrderDto, String remarks) throws ServiceException {
        if (StringUtil.isNotEmpty(remarks)) {
            serviceOrderDto.setRemarks(remarks);
            if (serviceOrderService.updateServiceOrder(serviceOrderDto) <= 0)
                LOG.error("文案修改失败! (remarks:" + remarks + ")");
        }
    }

    @RequestMapping(value = "/refuse", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> refuse(@RequestParam(value = "id") int id,
                                            @RequestParam(value = "state") String state,
                                            @RequestParam(value = "refuseReason", required = false) String refuseReason,
                                            @RequestParam(value = "closedReason", required = false) String closedReason, HttpServletRequest request,
                                            HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            if (ReviewAdviserStateEnum.COMPLETE.toString().equalsIgnoreCase(state)
                    || ReviewOfficialStateEnum.FINISH.toString().equalsIgnoreCase(state))
                return new Response<ServiceOrderDTO>(1, "完成操作请调用'approval'接口.", null);
            // 获取服务订单
            ServiceOrderDTO serviceOrderDto = null;
            try {
                serviceOrderDto = serviceOrderService.getServiceOrderById(id);
            } catch (ServiceException e) {
                return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
            }
            // 审核
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null)
                if ("SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                        || "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (ReviewAdviserStateEnum.get(state) != null)
                        if (ReviewAdviserStateEnum.PENDING.toString().equals(state.toUpperCase())) // 顾问撤回同时修改文案和mara状态
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(), state.toUpperCase(),
                                            ReviewOfficialStateEnum.PENDING.toString(),
                                            ReviewMaraStateEnum.WAIT.toString(), null));
                        else if (ReviewOfficialStateEnum.REVIEW.toString().equals(state.toUpperCase())) // 顾问驳回同时修改mara状态
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(), state.toUpperCase(),
                                            ReviewMaraStateEnum.REVIEW.toString(), null, null));
                        else if (ReviewOfficialStateEnum.CLOSE.toString().equals(state.toUpperCase())) { // 顾问关闭同时修改文案状态
                            serviceOrderService.finish(id);
                            // 更新关闭原因
                            if (StringUtil.isNotEmpty(closedReason)) {
                                serviceOrderDto.setClosedReason(closedReason);
                                serviceOrderService.updateServiceOrder(serviceOrderDto);
                            }
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(), state.toUpperCase(),
                                            null, ReviewOfficialStateEnum.CLOSE.toString(), null));
                        } else
                            return new Response<ServiceOrderDTO>(0, serviceOrderService.refuse(id,
                                    adminUserLoginInfo.getId(), state.toUpperCase(), null, null, null));
                    else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else if ("MA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (!"VISA".equalsIgnoreCase(serviceOrderDto.getType()))
                        return new Response<ServiceOrderDTO>(1, "Mara审核仅限签证服务订单!", null);
                    if (ReviewMaraStateEnum.get(state) != null) {
                        // 更新驳回原因
                        if (StringUtil.isNotEmpty(refuseReason)) {
                            serviceOrderDto.setRefuseReason(refuseReason);
                            serviceOrderService.updateServiceOrder(serviceOrderDto);
                        }
                        if (ReviewMaraStateEnum.REVIEW.toString().equals(state.toUpperCase())) { // mara驳回同时修改顾问状态
                            serviceOrderService.updateServiceOrderRviewState(id, null);
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.REVIEW.toString(), state.toUpperCase(),
                                            ReviewOfficialStateEnum.REVIEW.toString(), null));
                        } else
                            return new Response<ServiceOrderDTO>(0, serviceOrderService.refuse(id,
                                    adminUserLoginInfo.getId(), null, state.toUpperCase(), null, null));
                    } else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else if ("WA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    if (ReviewOfficialStateEnum.get(state) != null) {
                        // 更新驳回原因
                        if (StringUtil.isNotEmpty(refuseReason)) {
                            serviceOrderDto.setRefuseReason(refuseReason);
                            serviceOrderService.updateServiceOrder(serviceOrderDto);
                        }
                        if (ReviewOfficialStateEnum.CLOSE.toString().equals(state.toUpperCase())) { // 文案关闭同时修改顾问状态
                            serviceOrderService.finish(id);
                            // 更新关闭原因
                            if (StringUtil.isNotEmpty(closedReason)) {
                                serviceOrderDto.setClosedReason(closedReason);
                                serviceOrderService.updateServiceOrder(serviceOrderDto);
                            }
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.CLOSE.toString(), null, state.toUpperCase(), null));
                        } else if (ReviewOfficialStateEnum.PENDING.toString().equals(state.toUpperCase())) // 文案驳回同时修改顾问状态
                            return new Response<ServiceOrderDTO>(0,
                                    serviceOrderService.refuse(id, adminUserLoginInfo.getId(),
                                            ReviewAdviserStateEnum.PENDING.toString(), null, state.toUpperCase(),
                                            null));
                        else
                            return new Response<ServiceOrderDTO>(0, serviceOrderService.refuse(id,
                                    adminUserLoginInfo.getId(), null, null, state.toUpperCase(), null));
                    } else
                        return new Response<ServiceOrderDTO>(1, "state错误!(" + state + ")", null);
                } else
                    return new Response<ServiceOrderDTO>(1, "该用户无审核权限!", null);
            else
                return new Response<ServiceOrderDTO>(1, "请登录!", null);
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/reviews", method = RequestMethod.GET)
    @ResponseBody
    public Response<List<ServiceOrderReviewDTO>> reviews(@RequestParam(value = "serviceOrderId") String serviceOrderId,
                                                         HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            return new Response<List<ServiceOrderReviewDTO>>(0,
                    serviceOrderService.reviews(StringUtil.toInt(serviceOrderId)));
        } catch (ServiceException e) {
            return new Response<List<ServiceOrderReviewDTO>>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/addComment", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> addComment(@RequestParam(value = "adminUserId", required = false) Integer adminUserId,
                                        @RequestParam(value = "serviceOrderId") Integer serviceOrderId,
                                        @RequestParam(value = "content") String content, @RequestParam(value = "score", required = false) String score,
                                        HttpServletRequest request, HttpServletResponse response) {
        try {
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            super.setPostHeader(response);
            ServiceOrderDTO serviceOrder = serviceOrderService.getServiceOrderById(serviceOrderId);
            if (serviceOrder == null)
                return new Response<Integer>(1, "服务订单为空.", 0);
            ServiceOrderCommentDTO serviceOrderCommentDto = new ServiceOrderCommentDTO();
            serviceOrderCommentDto
                    .setAdminUserId(adminUserLoginInfo != null ? adminUserLoginInfo.getId() : adminUserId);
            serviceOrderCommentDto.setServiceOrderId(serviceOrderId);
            serviceOrderCommentDto.setContent(content);
            serviceOrderCommentDto.setApList(adminUserLoginInfo.getApList());
            if (StringUtil.isEmpty(score) || "0".equals(score)) {
                serviceOrderCommentDto.setScore(0);
            }
            if (StringUtil.isNotEmpty(score) && Integer.parseInt(score) > 0) {
                if (adminUserLoginInfo != null && "WA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                    List<ServiceOrderCommentDTO> serviceOrderCommentDTOS = serviceOrderService.listComment(serviceOrderId);
                    if (serviceOrderCommentDTOS != null) {
                        for (ServiceOrderCommentDTO serviceOrderCommentDTO : serviceOrderCommentDTOS) {
                            if (serviceOrderCommentDTO.getScore() > 0) {
                                return new Response<Integer>(1, "当前订单已经打分，请勿重复打分");
                            }
                        }
                    }
                    serviceOrderCommentDto.setScore(Integer.parseInt(score));
                    serviceOrderCommentDto.setScoreOfficialId(adminUserLoginInfo.getOfficialId());
                    serviceOrderService.addComment(serviceOrderCommentDto);
                }
                return new Response<Integer>(0, serviceOrderCommentDto.getId());
            } else {
                if (serviceOrderService.addComment(serviceOrderCommentDto) > 0) {
                    // 发送邮件
                    String serviceType = "?";
                    if ("VISA".equalsIgnoreCase(serviceOrder.getType()))
                        serviceType = "签证";
                    else if ("OVST".equalsIgnoreCase(serviceOrder.getType()))
                        serviceType = "留学";
                    else if ("SIV".equalsIgnoreCase(serviceOrder.getType()))
                        serviceType = "独立技术移民";
                    else if ("NSV".equalsIgnoreCase(serviceOrder.getType()))
                        serviceType = "雇主担保";
                    else if ("MT".equalsIgnoreCase(serviceOrder.getType()))
                        serviceType = "曼拓";
                    String title = "您的" + serviceType + "订单" + serviceOrder.getId() + "有最新评论";
                    String message = "您的服务订单有一条新的评论，请及时查看．<br/>服务订单类型:" + serviceType + "<br/>申请人:"
                            + (serviceOrder.getUser() != null ? serviceOrder.getUser().getName() : "") + "<br/>订单ID:"
                            + serviceOrder.getId() + "<br/>评论内容:" + serviceOrderCommentDto.getContent() + "<br/>评论时间:"
                            + new Date()
                            + "<br/><br/><a href='https://yongjinbiao.zhinanzhen.org/webroot_new/serviceorderdetail/id?"
                            + serviceOrder.getId() + "'>服务订单详情</a>";
                    String email = "";
                    if (adminUserLoginInfo != null && "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                        OfficialDTO official = serviceOrder.getOfficial();
                        if (official != null)
                            email = official.getEmail();
                        MaraDTO mara = serviceOrder.getMara();
                        if (mara != null)
                            if ("".equals(email))
                                email = mara.getEmail();
                            else
                                email = email + "," + mara.getEmail();
                    } else if (adminUserLoginInfo != null && "WA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                        AdviserDTO adviser = serviceOrder.getAdviser();
                        if (adviser != null)
                            email = adviser.getEmail();
                        MaraDTO mara = serviceOrder.getMara();
                        if (mara != null)
                            if ("".equals(email))
                                email = mara.getEmail();
                            else
                                email = email + "," + mara.getEmail();
                    } else if (adminUserLoginInfo != null && "MA".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                        MaraDTO mara = serviceOrder.getMara();
                        if (mara != null)
                            if ("".equals(email))
                                email = mara.getEmail();
                            else
                                email = email + "," + mara.getEmail();
                    } else if (adminUserLoginInfo != null && "M".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
                        OfficialDTO official = serviceOrder.getOfficial();
                        if (official != null)
                            email = official.getEmail();
                        AdviserDTO adviser = serviceOrder.getAdviser();
                        if (adviser != null)
                            if ("".equals(email))
                                email = adviser.getEmail();
                            else
                                email = email + "," + adviser.getEmail();
                    }
                    if (!"".equals(email))
                        SendEmailUtil.send(email, title, message);
                    return new Response<Integer>(0, serviceOrderCommentDto.getId());
                } else
                    return new Response<Integer>(1, "创建失败.", 0);
            }
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), 0);
        }
    }

    @RequestMapping(value = "/countComment", method = RequestMethod.GET)
    @ResponseBody
    public Response<Integer> countComment(@RequestParam(value = "serviceOrderId") Integer serviceOrderId,
                                          HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            return new Response<Integer>(0, serviceOrderService.listComment(serviceOrderId).size());
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/listComment", method = RequestMethod.GET)
    @ResponseBody
    public Response<List<ServiceOrderCommentDTO>> listComment(
            @RequestParam(value = "serviceOrderId") Integer serviceOrderId,
            HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            return new Response<List<ServiceOrderCommentDTO>>(0, serviceOrderService.listComment(serviceOrderId));
        } catch (ServiceException e) {
            return new Response<List<ServiceOrderCommentDTO>>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/listAdviserVisa", method = RequestMethod.GET)
    @ResponseBody
    public Response<List<VisaDO>> getCommissionOrderList(@RequestParam(value = "id") int id,
                                                         HttpServletRequest request) {
        try {
            List<VisaDO> commissionOrderList = serviceOrderService.getCommissionOrderList(id);
            return new Response<>(0, commissionOrderList);
        } catch (ServiceException e) {
            return new Response<>(1, e.getMessage(), null);
        }

    }

    @RequestMapping(value = "/deleteComment", method = RequestMethod.GET)
    @ResponseBody
    public Response<Integer> deleteComment(@RequestParam(value = "id") int id, HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            return new Response<Integer>(0, serviceOrderService.deleteComment(id));
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), 0);
        }
    }

    //

    @RequestMapping(value = "/addOfficialRemarks", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> addOfficialRemarks(@RequestParam(value = "serviceOrderId") Integer serviceOrderId,
                                                @RequestParam(value = "content") String content, HttpServletRequest request, HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo != null)
            if (adminUserLoginInfo == null || !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    || adminUserLoginInfo.getOfficialId() == null)
                return new Response<Integer>(1, "仅限文案操作.", null);
        try {
            super.setPostHeader(response);
            ServiceOrderDTO serviceOrder = serviceOrderService.getServiceOrderById(serviceOrderId);
            if (serviceOrder == null)
                return new Response<Integer>(1, "服务订单为空.", 0);
            ServiceOrderOfficialRemarksDTO serviceOrderOfficialRemarksDto = new ServiceOrderOfficialRemarksDTO();
            serviceOrderOfficialRemarksDto.setOfficialId(adminUserLoginInfo.getOfficialId());
            serviceOrderOfficialRemarksDto.setServiceOrderId(serviceOrderId);
            serviceOrderOfficialRemarksDto.setContent(content);
            if (serviceOrderService.addOfficialRemarks(serviceOrderOfficialRemarksDto) > 0)
                return new Response<Integer>(0, serviceOrderOfficialRemarksDto.getId());
            else
                return new Response<Integer>(1, "创建失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), 0);
        }
    }

    @RequestMapping(value = "/updateOfficialRemarks", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateOfficialRemarks(@RequestParam(value = "id") Integer id,
                                                   @RequestParam(value = "content") String content, HttpServletRequest request, HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo != null)
            if (adminUserLoginInfo == null || !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    || adminUserLoginInfo.getOfficialId() == null)
                return new Response<Integer>(1, "仅限文案操作.", null);
        try {
            super.setPostHeader(response);
            ServiceOrderOfficialRemarksDTO serviceOrderOfficialRemarksDto = new ServiceOrderOfficialRemarksDTO();
            serviceOrderOfficialRemarksDto.setId(id);
            serviceOrderOfficialRemarksDto.setOfficialId(adminUserLoginInfo.getOfficialId());
            serviceOrderOfficialRemarksDto.setContent(content);
            if (serviceOrderService.updateOfficialRemarks(serviceOrderOfficialRemarksDto) > 0)
                return new Response<Integer>(0, serviceOrderOfficialRemarksDto.getId());
            else
                return new Response<Integer>(1, "修改失败.", 0);
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), 0);
        }
    }

    @RequestMapping(value = "/listOfficialRemarks", method = RequestMethod.GET)
    @ResponseBody
    public Response<List<ServiceOrderOfficialRemarksDTO>> listOfficialRemarks(
            @RequestParam(value = "serviceOrderId") Integer serviceOrderId, HttpServletRequest request,
            HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo != null)
            if (adminUserLoginInfo == null || !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    || adminUserLoginInfo.getOfficialId() == null)
                return new Response<List<ServiceOrderOfficialRemarksDTO>>(1, "仅限文案操作.", null);
        try {
            super.setGetHeader(response);
            return new Response<List<ServiceOrderOfficialRemarksDTO>>(0,
                    serviceOrderService.listOfficialRemarks(serviceOrderId, adminUserLoginInfo.getOfficialId()));
        } catch (ServiceException e) {
            return new Response<List<ServiceOrderOfficialRemarksDTO>>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/deleteOfficialRemarks", method = RequestMethod.GET)
    @ResponseBody
    public Response<Integer> deleteOfficialRemarks(@RequestParam(value = "id") int id, HttpServletRequest request,
                                                   HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo != null)
            if (adminUserLoginInfo == null || !"WA".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    || adminUserLoginInfo.getOfficialId() == null)
                return new Response<Integer>(1, "仅限文案操作.", null);
        try {
            super.setGetHeader(response);
            return new Response<Integer>(0, serviceOrderService.deleteServiceOrderOfficialRemarksDTO(id));
        } catch (ServiceException e) {
            return new Response<Integer>(1, e.getMessage(), 0);
        }
    }

    @RequestMapping(value = "/down", method = RequestMethod.GET)
    @ResponseBody
    public void down(@RequestParam(value = "id", required = false) Integer id,
                     @RequestParam(value = "type", required = false) String type,
                     @RequestParam(value = "state", required = false) String state,
                     @RequestParam(value = "auditingState", required = false) String auditingState,
                     @RequestParam(value = "reviewState", required = false) String reviewState,
                     @RequestParam(value = "urgentState", required = false) String urgentState,
                     @RequestParam(value = "startGmtCreate", required = false) String startMaraApprovalDate,
                     @RequestParam(value = "endGmtCreate", required = false) String endMaraApprovalDate,
                     @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                     @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                     @RequestParam(value = "startReadcommittedDate", required = false) String startReadcommittedDate,
                     @RequestParam(value = "endReadcommittedDate", required = false) String endReadcommittedDate,
                     @RequestParam(value = "startFinishDate", required = false) String startFinishDate,
                     @RequestParam(value = "endFinishDate", required = false) String endFinishDate,
                     @RequestParam(value = "adviserRegionId", required = false) Integer adviserRegionId,
                     @RequestParam(value = "officialRegionId", required = false) Integer officialRegionId,
                     @RequestParam(value = "userId", required = false) Integer userId,
                     @RequestParam(value = "userName", required = false) String userName,
                     @RequestParam(value = "applicantName", required = false) String applicantName,
                     @RequestParam(value = "maraId", required = false) Integer maraId,
                     @RequestParam(value = "adviserId", required = false) Integer adviserId,
                     @RequestParam(value = "officialId", required = false) Integer officialId,
                     @RequestParam(value = "officialTagId", required = false) Integer officialTagId,
                     @RequestParam(value = "isNotApproved", required = false) Boolean isNotApproved,
                     @RequestParam(value = "serviceId", required = false) Integer serviceId,
                     @RequestParam(value = "servicePackageId", required = false) Integer servicePackageId,
                     @RequestParam(value = "courseId", required = false) Integer courseId,
                     @RequestParam(value = "tradingName", required = false) String tradingName,
                     @RequestParam(value = "schoolLocation", required = false) Integer schoolLocation,
                     @RequestParam(value = "schoolId", required = false) Integer schoolId, HttpServletRequest request,
                     HttpServletResponse response) {
        List<String> excludeTypeList = null;
        String excludeState = null;
        List<String> stateList = null;
        if (state != null && !"".equals(state))
            stateList = new ArrayList<>(Arrays.asList(state.split(",")));
        List<String> reviewStateList = null;
        if (reviewState != null && !"".equals(reviewState))
            reviewStateList = new ArrayList<>(Arrays.asList(reviewState.split(",")));
        Integer newMaraId = getMaraId(request);
        if (newMaraId != null) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            maraId = newMaraId;
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
            reviewStateList = new ArrayList<>();
            reviewStateList.add(ServiceOrderReviewStateEnum.ADVISER.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.MARA.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.OFFICIAL.toString());
        }
        Integer newOfficialId = getOfficialId(request);
        if (newOfficialId != null) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            if (getOfficialAdminId(request) == null)
                officialId = newOfficialId; // 非文案管理员就只显示自己的单子
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
        }

        List<Integer> adviserRegionIdList = null;
        if (adviserRegionId != null && adviserRegionId > 0)
            adviserRegionIdList = ListUtil.buildArrayList(adviserRegionId);

        List<Integer> officialRegionIdList = null;
        if (officialRegionId != null && officialRegionId > 0)
            officialRegionIdList = ListUtil.buildArrayList(officialRegionId);

        try {
            super.setGetHeader(response);
            // 处理顾问管理员
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null && "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && adminUserLoginInfo.getRegionId() != null && adminUserLoginInfo.getRegionId() > 0) {
                List<RegionDTO> regionList = regionService.listRegion(adminUserLoginInfo.getRegionId());
                adviserRegionIdList = ListUtil.buildArrayList(adminUserLoginInfo.getRegionId());
                for (RegionDTO region : regionList)
                    adviserRegionIdList.add(region.getId());
            } else {
                Integer newAdviserId = getAdviserId(request);
                if (newAdviserId != null)
                    adviserId = newAdviserId;
            }
            List<ServiceOrderDTO> serviceOrderLists = new ArrayList<>();
            List<ServiceOrderDTO> serviceOrderList = null;
            if (id != null && id > 0) {
                ServiceOrderDTO serviceOrder = serviceOrderManageService.getServiceOrderById(id);
                if (serviceOrder != null)
                    serviceOrderLists.add(serviceOrder);
            }
            if (id == null) {
                serviceOrderList = serviceOrderManageService.listServiceOrder(type, excludeTypeList, excludeState, stateList,
                        auditingState, reviewStateList, urgentState, startMaraApprovalDate, endMaraApprovalDate,
                        startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate,
                        endReadcommittedDate, startFinishDate, endFinishDate, adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId,
                        officialId, officialTagId, 0, 0, isNotApproved != null ? isNotApproved : false, 0, 9999, null,
                        serviceId, servicePackageId, schoolId, null, null, null, courseId, tradingName, schoolLocation);

                for (ServiceOrderDTO serviceOrderDTO : serviceOrderList) {
                    serviceOrderLists.add(serviceOrderDTO);
                }
                if (newOfficialId != null)
                    for (ServiceOrderDTO so : serviceOrderList)
                        so.setOfficialNotes(serviceOrderService.listOfficialRemarks(so.getId(), newOfficialId)); // 写入note
            }
            response.reset();// 清空输出流
            String tableName = "ServiceOrderInformation";
            response.setHeader("Content-disposition",
                    "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
            response.setContentType("application/msexcel");

            OutputStream os = response.getOutputStream();
            Workbook wb;
            InputStream is;
            try {
                is = this.getClass().getResourceAsStream("/ServiceOrderTemplate.xls");
            } catch (Exception e) {
                throw new Exception("模版不存在");
            }
            try {
                wb = Workbook.getWorkbook(is);
            } catch (Exception e) {
                throw new Exception("模版格式不支持");
            }
            WorkbookSettings settings = new WorkbookSettings();
            settings.setWriteAccess(null);
            jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

            if (wbe == null) {
                System.out.println("wbe is null !os=" + os + ",wb" + wb);
            } else {
                System.out.println("wbe not null !os=" + os + ",wb" + wb);
            }
            WritableSheet sheet = wbe.getSheet(0);
            WritableCellFormat cellFormat = new WritableCellFormat();
            cellFormat.setAlignment(Alignment.CENTRE);
            cellFormat.setVerticalAlignment(VerticalAlignment.CENTRE);
            WritableCellFormat redFormat = new WritableCellFormat();
            redFormat.setBackground(Colour.RED);
            redFormat.setAlignment(Alignment.CENTRE);
            redFormat.setVerticalAlignment(VerticalAlignment.CENTRE);
            WritableCellFormat yellowFormat = new WritableCellFormat();
            yellowFormat.setBackground(Colour.YELLOW);
            yellowFormat.setAlignment(Alignment.CENTRE);
            yellowFormat.setVerticalAlignment(VerticalAlignment.CENTRE);
            WritableCellFormat greenFormat = new WritableCellFormat();
            greenFormat.setBackground(Colour.GREEN);
            greenFormat.setAlignment(Alignment.CENTRE);
            greenFormat.setVerticalAlignment(VerticalAlignment.CENTRE);
            sheet.addCell(new Label(21, 0, "是否推荐顾问订单", cellFormat));
            sheet.setColumnView(21, 20);
            sheet.addCell(new Label(22, 0, "服务费", cellFormat));
            sheet.setColumnView(22, 20);
            sheet.addCell(new Label(23, 0, "职评评估机构", cellFormat));
            sheet.setColumnView(23, 25);
            int conCurrentCoeColumn = ConCurrentCoeExport.addHeader(sheet);
            int i = 1;
            for (ServiceOrderDTO orderList : serviceOrderLists) {
                if (!"OVST".equalsIgnoreCase(orderList.getType())) {
                    sheet.addCell(new Label(0, i, orderList.getId() + "", redFormat));
                    sheet.addCell(new Label(1, i, orderList.getGmtCreate() != null ? sdf.format(orderList.getGmtCreate()) : "", redFormat));
                    sheet.addCell(new Label(2, i, orderList.getOfficialApprovalDate() != null ? sdf.format(orderList.getOfficialApprovalDate()) : "", redFormat));
                    sheet.addCell(new Label(3, i, orderList.getFinishDate() != null ? sdf.format(orderList.getFinishDate()) : "", redFormat));
                    sheet.addCell(new Label(4, i, orderList.getReadcommittedDate() != null ? sdf.format(orderList.getReadcommittedDate()) : "", redFormat));
                    sheet.addCell(new Label(5, i, orderList.getUserId() + "", redFormat));
                    if (orderList.getUser() != null) {
                        sheet.addCell(new Label(6, i, orderList.getUser().getName() + "", redFormat));
                        sheet.addCell(new Label(7, i, sdf.format(orderList.getUser().getBirthday()), redFormat));
                        sheet.addCell(new Label(8, i, orderList.getUser().getPhone(), redFormat));
                    } else {
                        sheet.addCell(new Label(6, i, "", redFormat));
                        sheet.addCell(new Label(7, i, "", redFormat));
                        sheet.addCell(new Label(8, i, "", redFormat));
                    }
                    if (orderList.getApplicant() != null) {
                        sheet.addCell(new Label(9, i, orderList.getApplicantId() + "", redFormat));
                        sheet.addCell(new Label(10, i,
                                orderList.getApplicant().getFirstname() + " " + orderList.getApplicant().getSurname(), redFormat));
                    } else {
                        sheet.addCell(new Label(9, i, "", redFormat));
                        sheet.addCell(new Label(10, i, "", redFormat));
                    }
                    sheet.addCell(new Label(11, i, orderList.getAdviser() != null ? orderList.getAdviser().getName() : "", redFormat));
                    sheet.addCell(new Label(12, i, orderList.getMara() != null ? orderList.getMara().getName() : "", redFormat));
                    sheet.addCell(new Label(13, i, orderList.getOfficial() != null ? orderList.getOfficial().getName() : "", redFormat));
                    if ("OVST".equalsIgnoreCase(orderList.getType())) {
                        sheet.addCell(new Label(14, i, "留学", redFormat));
                    } else {
                        sheet.addCell(new Label(14, i, "", redFormat));
                    }

                    sheet.addCell(new Label(15, i, "", redFormat));
                    sheet.addCell(new Label(16, i, "", redFormat));
                    sheet.addCell(new Label(17, i, "", redFormat));
                    sheet.addCell(new Label(18, i, "", redFormat));
                    if (StringUtil.isNotEmpty(orderList.getIsInsuranceCompany())) {
                        sheet.addCell(new Label(19, i, orderList.getIsInsuranceCompany().equalsIgnoreCase("0") ? "是" : "否", redFormat));
                    } else {
                        sheet.addCell(new Label(19, i, "否", redFormat));
                    }
                    sheet.addCell(new Label(20, i, orderList.getRemarks() != null ? orderList.getRemarks() : "", redFormat));
                    boolean hasRecommendation = orderList.getRecommendAdviserId() != null
                            && orderList.getRecommendAdviserId() > 0
                            && !orderList.getRecommendAdviserId().equals(orderList.getAdviserId());
                    sheet.addCell(new Label(21, i, hasRecommendation ? "是" : "否", redFormat));
                    sheet.addCell(new jxl.write.Number(22, i, orderList.getReceivable(), redFormat));
                    sheet.addCell(new Label(23, i, "", redFormat));
                    sheet.addCell(new Label(conCurrentCoeColumn, i, "", redFormat));
                    sheet.setRowView(i, 600);
                    i++;
                }
                List<ServiceOrderDTO> subServiceOrders = orderList.getSubServiceOrders();
                for (ServiceOrderDTO so : subServiceOrders) {
                    WritableCellFormat subRowFormat = "true".equals(so.getConCurrentCoe()) ? yellowFormat
                            : "true".equals(so.getIsTransfer()) ? greenFormat : cellFormat;
                    sheet.addCell(new Label(0, i, so.getId() + "", subRowFormat));
                    sheet.addCell(new Label(1, i, so.getGmtCreate() != null ? sdf.format(so.getGmtCreate()) : "", subRowFormat));
                    sheet.addCell(new Label(2, i, so.getOfficialApprovalDate() != null ? sdf.format(so.getOfficialApprovalDate()) : "", subRowFormat));
                    sheet.addCell(new Label(3, i, so.getFinishDate() != null ? sdf.format(so.getFinishDate()) : "", subRowFormat));
                    sheet.addCell(new Label(4, i, so.getReadcommittedDate() != null ? sdf.format(so.getReadcommittedDate()) : "", subRowFormat));
                    sheet.addCell(new Label(5, i, so.getUserId() + "", subRowFormat));
                    if (so.getUser() != null) {
                        sheet.addCell(new Label(6, i, so.getUser().getName() + "", subRowFormat));
                        sheet.addCell(new Label(7, i, sdf.format(so.getUser().getBirthday()), subRowFormat));
                        sheet.addCell(new Label(8, i, so.getUser().getPhone(), subRowFormat));
                    } else {
                        sheet.addCell(new Label(6, i, "", subRowFormat));
                        sheet.addCell(new Label(7, i, "", subRowFormat));
                        sheet.addCell(new Label(8, i, "", subRowFormat));
                    }
                    if (so.getApplicant() != null) {
                        sheet.addCell(new Label(9, i, so.getApplicantId() + "", subRowFormat));
                        sheet.addCell(new Label(10, i,
                                so.getApplicant().getFirstname() + " " + so.getApplicant().getSurname(), subRowFormat));
                    } else {
                        sheet.addCell(new Label(9, i, "", subRowFormat));
                        sheet.addCell(new Label(10, i, "", subRowFormat));
                    }
                    sheet.addCell(new Label(11, i, so.getAdviser() != null ? so.getAdviser().getName() : "", subRowFormat));
                    sheet.addCell(new Label(12, i, so.getMara() != null ? so.getMara().getName() : "", subRowFormat));
                    sheet.addCell(new Label(13, i, so.getOfficial() != null ? so.getOfficial().getName() : "", subRowFormat));

                    if (so.getService() != null) {
                        String servicepakageName = "";
                        String tmp = "";
                        if (so.getServicePackage() != null) {
                            String servicePackagetype = so.getServicePackage().getType();
                            servicepakageName = getTypeStrOfServicePackageDTO(servicePackagetype);
                            tmp = "-";
                        }
                        if ("雇主担保".equalsIgnoreCase(so.getService().getName())) {
                            sheet.addCell(new Label(14, i, so.getService().getName() + "-" + so.getService().getCode() + tmp + servicepakageName, subRowFormat));
                        } else {
                            sheet.addCell(new Label(14, i, so.getService().getName(), subRowFormat));
                        }

                        sheet.addCell(new Label(15, i, so.getService().getCode() + tmp + servicepakageName, subRowFormat));
                        String assessName = so.getServiceAssessDO() == null ? null : so.getServiceAssessDO().getName();
                        String categoryName = so.getServiceCategory() == null ? null : so.getServiceCategory().getName();
                        if (StringUtil.isNotEmpty(assessName) || StringUtil.isNotEmpty(categoryName)
                                || StringUtil.isNotEmpty(so.getCompletionPhase())) {
                            // 与文案佣金导出保持一致，项目列包含职评类别、职业及该服务订单的结算阶段。
                            VisaOfficialExportServiceDO exportService = new VisaOfficialExportServiceDO();
                            exportService.setServiceName(so.getService().getName());
                            exportService.setServiceCode(so.getService().getCode());
                            exportService.setCategoryName(categoryName);
                            exportService.setAssessName(assessName);
                            exportService.setCompletionPhase(so.getCompletionPhase());
                            sheet.addCell(new Label(15, i, exportService.serviceItem(), subRowFormat));
                        }
                    }
                    if (so.getSchool() != null) {
                        sheet.addCell(new Label(14, i, " 留学 ", subRowFormat));
                        sheet.addCell(new Label(15, i, so.getSchool().getName(), subRowFormat));
                    } else if (so.getSchoolInstitutionListDTO() != null) {
                        sheet.addCell(new Label(14, i, " 留学 ", subRowFormat));
                        sheet.addCell(new Label(15, i,
                                so.getSchoolInstitutionListDTO().getName() + "-"
                                        + so.getSchoolInstitutionListDTO().getSchoolCourseDO().getCourseName(),
                                subRowFormat));
                    }
                    if ("ZX".equalsIgnoreCase(so.getType())) {
                        sheet.addCell(new Label(14, i, " 咨询 ", subRowFormat));
                        sheet.addCell(new Label(15, i, so.getService().getCode(), subRowFormat));
                    }

                    if (so.getState().equalsIgnoreCase("PENDING"))
                        sheet.addCell(new Label(16, i, "待提交审核", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("REVIEW"))
                        sheet.addCell(new Label(16, i, "资料待审核", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("OREVIEW"))
                        sheet.addCell(new Label(16, i, "资料审核中", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("FINISH"))
                        sheet.addCell(new Label(16, i, "资料已审核", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("APPLY"))
                        sheet.addCell(new Label(16, i, "服务申请中", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("APPLY_FAILED"))
                        sheet.addCell(new Label(16, i, "申请失败", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("COMPLETE")) {
                        sheet.addCell(new Label(16, i, "申请成功", subRowFormat));
                        if (so.getType().equalsIgnoreCase("ZX"))
                            sheet.addCell(new Label(16, i, "订单完成", subRowFormat));
                    } else if (so.getState().equalsIgnoreCase("RECEIVED"))
                        sheet.addCell(new Label(16, i, "已收款凭证已提交", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("COMPLETE_FD"))
                        sheet.addCell(new Label(16, i, "财务转账完成", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("PAID"))
                        sheet.addCell(new Label(16, i, "COE已下", subRowFormat));
                    else if (so.getState().equalsIgnoreCase("CLOSE")) {
                        String str = "已关闭";
                        if (StringUtil.isNotEmpty(so.getClosedReason()))
                            str = StringUtil.merge(str, "(", so.getClosedReason(), ")");
                        sheet.addCell(new Label(16, i, str, subRowFormat));
                    } else if (so.getState().equalsIgnoreCase("WAIT"))
                        sheet.addCell(new Label(16, i, "已提交MARA审核", subRowFormat));
                    sheet.addCell(new Label(17, i, so.getRealPeopleNumber() + "", subRowFormat));
                    sheet.addCell(new Label(18, i, so.getOfferType() != null ? so.getOfferType() + "" : "", subRowFormat));
                    if (StringUtil.isNotEmpty(so.getIsInsuranceCompany())) {
                        sheet.addCell(new Label(19, i, so.getIsInsuranceCompany().equalsIgnoreCase("0") ? "是" : "否", subRowFormat));
                    } else {
                        sheet.addCell(new Label(19, i, "否", subRowFormat));
                    }
                    sheet.addCell(new Label(20, i, so.getRemarks() != null ? so.getRemarks() : "", subRowFormat));
                    boolean hasRecommendation = so.getRecommendAdviserId() != null
                            && so.getRecommendAdviserId() > 0
                            && !so.getRecommendAdviserId().equals(so.getAdviserId());
                    sheet.addCell(new Label(21, i, hasRecommendation ? "是" : "否", subRowFormat));
                    sheet.addCell(new jxl.write.Number(22, i, so.getReceivable(), subRowFormat));
                    sheet.addCell(new Label(23, i,
                            so.getAssessmentInstitution() == null ? "" : so.getAssessmentInstitution(), subRowFormat));
                    sheet.addCell(new Label(conCurrentCoeColumn, i, ConCurrentCoeExport.format(so.getConCurrentCoe()), subRowFormat));
                    i++;
                }
            }
            wbe.write();
            wbe.close();
        } catch (Exception e) {
            e.printStackTrace();
            return;
        }
    }


    @RequestMapping(value = "/down_V2", method = RequestMethod.GET)
    @ResponseBody
    public Response<String> down_V2(@RequestParam(value = "id", required = false) Integer id,
                                    @RequestParam(value = "type", required = false) String type,
                                    @RequestParam(value = "state", required = false) String state,
                                    @RequestParam(value = "auditingState", required = false) String auditingState,
                                    @RequestParam(value = "reviewState", required = false) String reviewState,
                                    @RequestParam(value = "urgentState", required = false) String urgentState,
                                    @RequestParam(value = "startMaraApprovalDate", required = false) String startMaraApprovalDate,
                                    @RequestParam(value = "endMaraApprovalDate", required = false) String endMaraApprovalDate,
                                    @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                                    @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                                    @RequestParam(value = "startReadcommittedDate", required = false) String startReadcommittedDate,
                                    @RequestParam(value = "endReadcommittedDate", required = false) String endReadcommittedDate,
                                    @RequestParam(value = "startFinishDate", required = false) String startFinishDate,
                                    @RequestParam(value = "endFinishDate", required = false) String endFinishDate,
                                    @RequestParam(value = "regionId", required = false) Integer regionId,
                                    @RequestParam(value = "userId", required = false) Integer userId,
                                    @RequestParam(value = "userName", required = false) String userName,
                                    @RequestParam(value = "applicantName", required = false) String applicantName,
                                    @RequestParam(value = "adviserRegionId", required = false) Integer adviserRegionId,
                                    @RequestParam(value = "officialRegionId", required = false) Integer officialRegionId,
                                    @RequestParam(value = "maraId", required = false) Integer maraId,
                                    @RequestParam(value = "adviserId", required = false) Integer adviserId,
                                    @RequestParam(value = "officialId", required = false) Integer officialId,
                                    @RequestParam(value = "officialTagId", required = false) Integer officialTagId,
                                    @RequestParam(value = "isNotApproved", required = false) Boolean isNotApproved,
                                    @RequestParam(value = "serviceId", required = false) Integer serviceId,
                                    @RequestParam(value = "courseId", required = false) Integer courseId,
                                    @RequestParam(value = "tradingName", required = false) String tradingName,
                                    @RequestParam(value = "schoolLocation", required = false) Integer schoolLocation,
                                    @RequestParam(value = "servicePackageId", required = false) Integer servicePackageId,
                                    @RequestParam(value = "schoolId", required = false) Integer schoolId, HttpServletRequest request,
                                    HttpServletResponse response) {
        List<String> excludeTypeList = null;
        String excludeState = null;
        List<String> stateList = null;
        if (state != null && !"".equals(state))
            stateList = new ArrayList<>(Arrays.asList(state.split(",")));
        List<String> reviewStateList = null;
        if (reviewState != null && !"".equals(reviewState))
            reviewStateList = new ArrayList<>(Arrays.asList(reviewState.split(",")));
        Integer newMaraId = getMaraId(request);
        if (newMaraId != null) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            maraId = newMaraId;
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
            reviewStateList = new ArrayList<>();
            reviewStateList.add(ServiceOrderReviewStateEnum.ADVISER.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.MARA.toString());
            reviewStateList.add(ServiceOrderReviewStateEnum.OFFICIAL.toString());
        }
        Integer newOfficialId = getOfficialId(request);
        if (newOfficialId != null) {
            excludeTypeList = ListUtil.buildArrayList("ZX");
            if (getOfficialAdminId(request) == null)
                officialId = newOfficialId; // 非文案管理员就只显示自己的单子
            excludeState = ReviewAdviserStateEnum.PENDING.toString();
        }

        List<Integer> adviserRegionIdList = null;
        if (adviserRegionId != null && adviserRegionId > 0)
            adviserRegionIdList = ListUtil.buildArrayList(adviserRegionId);

        List<Integer> officialRegionIdList = null;
        if (officialRegionId != null && officialRegionId > 0)
            officialRegionIdList = ListUtil.buildArrayList(officialRegionId);


        JSONObject setupExcelJsonObjectTmp = null;
        try {
            super.setGetHeader(response);
            // 处理顾问管理员
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo != null && "GW".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && adminUserLoginInfo.getRegionId() != null && adminUserLoginInfo.getRegionId() > 0) {
                List<RegionDTO> regionList = regionService.listRegion(adminUserLoginInfo.getRegionId());
                adviserRegionIdList = ListUtil.buildArrayList(adminUserLoginInfo.getRegionId());
                for (RegionDTO region : regionList)
                    adviserRegionIdList.add(region.getId());
            } else {
                Integer newAdviserId = getAdviserId(request);
                if (newAdviserId != null)
                    adviserId = newAdviserId;
            }
            List<ServiceOrderDTO> serviceOrderLists = new ArrayList<>();
            List<ServiceOrderDTO> serviceOrderList = null;
            if (id != null && id > 0) {
                ServiceOrderDTO serviceOrder = serviceOrderManageService.getServiceOrderById(id);
                if (serviceOrder != null)
                    serviceOrderLists.add(serviceOrder);
            }
            if (id == null) {
                serviceOrderList = serviceOrderManageService.listServiceOrder(type, excludeTypeList, excludeState, stateList,
                        auditingState, reviewStateList, urgentState, startMaraApprovalDate, endMaraApprovalDate,
                        startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate,
                        endReadcommittedDate, startFinishDate, endFinishDate, adviserRegionIdList, officialRegionIdList, userId, userName, applicantName, maraId, adviserId,
                        officialId, officialTagId, 0, 0, isNotApproved != null ? isNotApproved : false, 0, 9999, null,
                        serviceId, servicePackageId, schoolId, null, null, null, courseId, tradingName, schoolLocation);

                for (ServiceOrderDTO serviceOrderDTO : serviceOrderList) {
                    serviceOrderLists.add(serviceOrderDTO);
                }
                if (newOfficialId != null)
                    for (ServiceOrderDTO so : serviceOrderList)
                        so.setOfficialNotes(serviceOrderService.listOfficialRemarks(so.getId(), newOfficialId)); // 写入note
            }

            // 获取token
            Map<String, Object> tokenMap = wxWorkService.getToken(WXWorkAPI.SECRET_EXCEL);
            if ((int)tokenMap.get("errcode") != 0){
                throw  new RuntimeException( tokenMap.get("errmsg").toString());
            }
            String customerToken = (String) tokenMap.get("access_token");

            // 创建表格
            String setupExcelAccessToken = WXWorkAPI.SETUP_EXCEL.replace("ACCESS_TOKEN", customerToken);
            final JSONObject[] parm = {new JSONObject()};
            parm[0].put("doc_type", 10);
            parm[0].put("doc_name", "ServiceOrderTemplate-" + sdf.format(new Date()));
            log.info("parm--------------------" + Arrays.toString(parm));
            log.info("setupExcelAccessToken-------------------" + setupExcelAccessToken);

            JSONObject setupExcelJsonObject = WXWorkAPI.sendPostBody_Map(setupExcelAccessToken, parm[0]);
            log.info("setupExcelJsonObject-------------" + setupExcelJsonObject.toString());
            String docid = setupExcelJsonObject.get("docid").toString();

            String url = setupExcelJsonObject.get("url").toString();
            LOG.info("setupExcelJsonObject-------------" + setupExcelJsonObject.toString());
            setupExcelJsonObjectTmp = setupExcelJsonObject;
            if ("0".equals(setupExcelJsonObject.get("errcode").toString())) {
                // 添加子表
                String accessTokenZiBiao = WXWorkAPI.CREATE_CHILE_TABLE.replace("ACCESS_TOKEN", customerToken);
                final JSONObject[] parmZiBiao = {new JSONObject()};
                parmZiBiao[0].put("docid", docid);
                JSONObject jsonObjectProperties = new JSONObject();
                jsonObjectProperties.put("title", "佣金订单导出信息");
                jsonObjectProperties.put("index", 2);
                parmZiBiao[0].put("properties", jsonObjectProperties);
                JSONObject jsonObject1 = WXWorkAPI.sendPostBody_Map(accessTokenZiBiao, parmZiBiao[0]);
                log.info("setupExcelJsonObject-------------" + jsonObject1.toString());

                // 获得sheetId
                Object properties = jsonObject1.get("properties");
                JSONObject jsonObject4 = JSONObject.parseObject(properties.toString());
                String sheetId = jsonObject4.get("sheet_id").toString();
                log.info("sheet_id-------------------" + sheetId);

                // 查询默认字段id
                String accessTokenMoRen = WXWorkAPI.GET_DEFAULT_FIELD.replace("ACCESS_TOKEN", customerToken);
                final JSONObject[] parmMoRen = {new JSONObject()};
                parmMoRen[0].put("docid", docid);
                parmMoRen[0].put("sheet_id", sheetId);
                parmMoRen[0].put("offset", 0);
                parmMoRen[0].put("limit", 10);
                JSONObject jsonObject5 = WXWorkAPI.sendPostBody_Map(accessTokenMoRen, parmMoRen[0]);
                log.info("setupExcelJsonObject-------------" + jsonObject5.toString());

                // 获取默认字段id
                String fieldId = "";
                Object fields = jsonObject5.get("fields");
                JSONArray jsonArray = JSONArray.parseArray(fields.toString());
                Iterator<Object> iteratorTmp = jsonArray.iterator();
                while (iteratorTmp.hasNext()) {
                    Object next = iteratorTmp.next();
                    JSONObject jsonObject = JSONObject.parseObject(next.toString());
                    fieldId = jsonObject.get("field_id").toString();
                    log.info("字段id----------------------" + fieldId);
                }

                // 更新字段
                String accessToken2 = WXWorkAPI.UPDATE_FIELD.replace("ACCESS_TOKEN", customerToken);
                final JSONObject[] parm2 = {new JSONObject()};
                parm2[0].put("docid", docid);
                parm2[0].put("sheet_id", sheetId);
                // 添加字段标题title
                List<String> exlceTitles = buildExlceTitle();
                List<JSONObject> fieldList = new ArrayList<>();
                for (String exlceTitle : exlceTitles) {
                    JSONObject jsonObjectField = new JSONObject();
                    jsonObjectField.put("field_title", exlceTitle);
                    jsonObjectField.put("field_type", "FIELD_TYPE_TEXT");
                    fieldList.add(jsonObjectField);
                }
                parm2[0].put("fields", fieldList);
                JSONObject jsonObject2 = WXWorkAPI.sendPostBody_Map(accessToken2, parm2[0]);
                log.info("setupExcelJsonObject-------------" + jsonObject2.toString());

                // 删除字段
                String accessTokenShanChu = WXWorkAPI.DELETE_FIELD.replace("ACCESS_TOKEN", customerToken);
                final JSONObject[] parmShanChu = {new JSONObject()};
                parmShanChu[0].put("docid", docid);
                parmShanChu[0].put("sheet_id", sheetId);
                List<String> fielIds = new ArrayList<>();
                fielIds.add(fieldId);
                parmShanChu[0].put("field_ids", fielIds);
                JSONObject informationExcelJsonObject = WXWorkAPI.sendPostBody_Map(accessTokenShanChu, parmShanChu[0]);
                log.info("setupExcelJsonObject-------------" + informationExcelJsonObject.toString());
                List<ServiceOrderDTO> finalServiceOrderList = serviceOrderList;
                Thread thread1 = new Thread(() -> {
                    try {
                        // 线程1的任务
                        if ("0".equals(informationExcelJsonObject.get("errcode").toString())) {
                            // 添加行记录
                            String accessTokenJiLu = WXWorkAPI.INSERT_ROW.replace("ACCESS_TOKEN", customerToken);
                            final JSONObject[] parmJiLu = {new JSONObject()};
                            parmJiLu[0].put("docid", docid);
                            parmJiLu[0].put("sheet_id", sheetId);
                                for (ServiceOrderDTO serviceOrderDTO : finalServiceOrderList) {
                                    JSONObject jsonObjectFILEDTITLE = buileExcelJsonObject(serviceOrderDTO);
                                    List<JSONObject> recordsList = new ArrayList<>();
                                    JSONObject jsonObjectValue = new JSONObject();
                                    jsonObjectValue.put("values", jsonObjectFILEDTITLE);
                                    recordsList.add(jsonObjectValue);
                                    parmJiLu[0].put("records", recordsList);
                                    JSONObject jsonObjectJiLu = WXWorkAPI.sendPostBody_Map(accessTokenJiLu, parmJiLu[0]);

                                    List<ServiceOrderDTO> subServiceOrders = serviceOrderDTO.getSubServiceOrders();
                                    for (ServiceOrderDTO subServiceOrder : subServiceOrders) {
                                        JSONObject jsonObjectFILEDTITLE1 = buileExcelJsonObject(subServiceOrder);
                                        List<JSONObject> recordsList1 = new ArrayList<>();
                                        JSONObject jsonObjectValue1 = new JSONObject();
                                        jsonObjectValue1.put("values", jsonObjectFILEDTITLE1);
                                        recordsList1.add(jsonObjectValue1);
                                        parmJiLu[0].put("records", recordsList1);
                                        WXWorkAPI.sendPostBody_Map(accessTokenJiLu, parmJiLu[0]);
                                    }

                                    log.info(accessTokenJiLu);
                                    log.info("jsonObjectJiLu-------------" + jsonObjectJiLu.toString());
                                }
                        }
                    } catch (Exception e) {
                        // 处理异常，例如记录日志
                        e.printStackTrace();
                    }
                });
                thread1.start();
            }
            // 使用StringBuilder来构建HTML字符串
            StringBuilder htmlBuilder = new StringBuilder();
            htmlBuilder.append("<a href=\"");
            htmlBuilder.append(url + "\""); // 插入链接的URL
            htmlBuilder.append(" target=\"_blank");
            htmlBuilder.append("\">");
            htmlBuilder.append("点击打开Excel链接"); // 插入链接的显示文本
            htmlBuilder.append("</a>");
            String apList = adminUserLoginInfo.getApList();
            switch (apList) {
                case "GW":
                    apList = "顾问";
                    break;
                case "WA":
                    apList = "文案";
                    break;
                case "KJ":
                    apList = "会计";
                    break;
                case "SUPERAD":
                    apList = "超级管理员";
                    break;
                default: apList = apList;
            }
//            WXWorkAPI.sendShareLinkMsg(url, adminUserLoginInfo.getUsername(), "服务订单导出");
            return new Response<>(0, "生成Excel成功， excel链接为：" + htmlBuilder);
        } catch (Exception e) {
            e.printStackTrace();
        }
        return new Response<>(0, "生成Excel成功， excel链接为：" + JSONObject.toJSONString(setupExcelJsonObjectTmp));
    }

    @RequestMapping(value = "/downExcel", method = RequestMethod.GET)
    @ResponseBody
    public void downExcel(@RequestParam(value = "type") String type,
                          @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                          @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                          @RequestParam(value = "subject", required = false) String subject,
                          @RequestParam(value = "regionId", required = false) String regionId,HttpServletRequest request,
                          HttpServletResponse response) {

        try {
            super.setGetHeader(response);
            List<EachRegionNumberDTO> eachRegionNumberDTOS = new ArrayList<>();
            if (StringUtil.isEmpty(subject)) // 导出签证/留学各个项目各个地区的个数
                eachRegionNumberDTOS = serviceOrderService.listServiceOrderGroupByForRegion(type,
                        startOfficialApprovalDate, endOfficialApprovalDate, Integer.valueOf(regionId));

            if (StringUtil.isNotEmpty(subject)) {
                List<EachSubjectCountDTO> eachSubjectCountDTOS = serviceOrderService
                        .eachSubjectCount(startOfficialApprovalDate, endOfficialApprovalDate);
                response.reset();// 清空输出流
                String tableName = "Subject";
                response.setHeader("Content-disposition",
                        "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
                response.setContentType("application/msexcel");

                OutputStream os = response.getOutputStream();
                Workbook wb;
                InputStream is;
                try {
                    is = this.getClass().getResourceAsStream("/SubjectTemplate.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + os + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + os + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                int i = 0;
                for (EachSubjectCountDTO each : eachSubjectCountDTOS) {
                    sheet.addCell(new Label(0, i, " 学校名称 ", cellFormat));
                    sheet.addCell(new Label(1, i, each.getName(), cellFormat));
                    sheet.addCell(new Label(0, i + 1, " 申请数量 ", cellFormat));
                    sheet.addCell(new Label(1, i + 1, each.getTotal() + "", cellFormat));
                    List<EachSubjectCountDTO.Subject> subjects = each.getSubject();
                    int n = 2;
                    for (EachSubjectCountDTO.Subject sub : subjects) {
                        sheet.addCell(new Label(n, i, sub.getSubjectName(), cellFormat));
                        sheet.addCell(new Label(n, i + 1, sub.getNumber() + "", cellFormat));
                        n++;
                    }
                    i += 2;
                }
                wbe.write();
                wbe.close();
                return;
            }


            if (StringUtil.isNotEmpty(regionId) && Integer.valueOf(regionId) > 0) {
                response.reset();// 清空输出流
                String tableName = "Information";
                response.setHeader("Content-disposition",
                        "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
                response.setContentType("application/msexcel");

                OutputStream os = response.getOutputStream();
                Workbook wb;
                InputStream is;
                try {
                    is = this.getClass().getResourceAsStream("/data1.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + os + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + os + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                if ("VISA".equalsIgnoreCase(type)) {
                    int i1 = Integer.parseInt(regionId);
                    List<Integer> objects = new ArrayList<>();
                    objects.add(i1);
                    Map<String, List<EachRegionNumberDTO>> eachRegionNumberDTOMap = eachRegionNumberDTOS.stream().collect(Collectors.groupingBy(EachRegionNumberDTO::getCode));
                    List<String> adviserDTOS = eachRegionNumberDTOS.stream().map(EachRegionNumberDTO::getAdviserName).distinct().collect(Collectors.toList());
                    Map<String, Integer> adviserSortMap = new HashMap<>();
                    AtomicInteger i = new AtomicInteger();
                    eachRegionNumberDTOMap.forEach((k, v) -> {
                        if (i.get() == 0) {
                            try {
                                sheet.addCell(new Label(0, i.get(), "排序", cellFormat));
                                sheet.addCell(new Label(1, i.get(), "签证项目", cellFormat));
                                sheet.addCell(new Label(2, i.get(), "总数", cellFormat));
                                int count = 3;
                                for (String adviserDTO : adviserDTOS) {
                                    sheet.addCell(new Label(count, i.get(), adviserDTO, cellFormat));
                                    adviserSortMap.put(adviserDTO, count);
                                    count++;
                                }
                            } catch (WriteException e) {
                                throw new RuntimeException(e);
                            }
                            i.getAndIncrement();
                        }
                        try {
                            sheet.addCell(new Label(0, i.get(), i.get() + ""));
                            sheet.addCell(new Label(1, i.get(), k + ""));
                            sheet.addCell(new Label(2, i.get(), v.stream().mapToInt(EachRegionNumberDTO::getCount).sum() + ""));
                            for (EachRegionNumberDTO eachRegionNumberDTO : v) {
                                Integer number = adviserSortMap.get(eachRegionNumberDTO.getAdviserName());
                                if (number != null && number > 0) {
                                    sheet.addCell(new Label(number, i.get(),  eachRegionNumberDTO.getCount() + ""));
                                }
                            }

                        } catch (WriteException e) {
                            throw new RuntimeException(e);
                        }
                        i.getAndIncrement();
                    });
                    wbe.write();
                    wbe.close();
                }
                if ("OVST".equalsIgnoreCase(type)) {
                    Map<String, List<EachRegionNumberDTO>> eachRegionNumberDTOMap = eachRegionNumberDTOS.stream().collect(Collectors.groupingBy(EachRegionNumberDTO::getServiceId));
                    List<String> adviserDTOS = eachRegionNumberDTOS.stream().map(EachRegionNumberDTO::getAdviserName).distinct().collect(Collectors.toList());
                    Map<String, Integer> adviserSortMap = new HashMap<>();
                    AtomicInteger i = new AtomicInteger();
                    eachRegionNumberDTOMap.forEach((k,v) -> {
                        if (i.get() == 0) {
                            try {
                                sheet.addCell(new Label(0, i.get(), "排序", cellFormat));
                                sheet.addCell(new Label(1, i.get(), "Institution Trading Name", cellFormat));
                                sheet.addCell(new Label(2, i.get(), "Institution Name", cellFormat));
                                sheet.addCell(new Label(3, i.get(), "总数", cellFormat));
                                int count = 4;
                                for (String adviserDTO : adviserDTOS) {
                                    sheet.addCell(new Label(count, i.get(), adviserDTO, cellFormat));
                                    adviserSortMap.put(adviserDTO, count);
                                    count++;
                                }
                            } catch (WriteException e) {
                                throw new RuntimeException(e);
                            }
                            i.getAndIncrement();
                        }
                        try {
                            sheet.addCell(new Label(0, i.get(), i.get() + ""));
                            sheet.addCell(new Label(1, i.get(), v.get(0).getInstitutionTradingName() + ""));
                            sheet.addCell(new Label(2, i.get(), v.get(0).getInstitutionName() + ""));
                            sheet.addCell(new Label(3, i.get(), v.stream().mapToInt(EachRegionNumberDTO::getCount).sum() + ""));
                            for (EachRegionNumberDTO eachRegionNumberDTO : v) {
                                Integer number = adviserSortMap.get(eachRegionNumberDTO.getAdviserName());
                                if (number != null && number > 0) {
                                    sheet.addCell(new Label(number, i.get(),  eachRegionNumberDTO.getCount() + ""));
                                }
                            }
                        } catch (WriteException e) {
                            throw new RuntimeException(e);
                        }
                        i.getAndIncrement();
                    });
                    wbe.write();
                    wbe.close();
                }
            } else {
                response.reset();// 清空输出流
                String tableName = "Information";
                response.setHeader("Content-disposition",
                        "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
                response.setContentType("application/msexcel");

                OutputStream os = response.getOutputStream();
                Workbook wb;
                InputStream is;
                try {
                    is = this.getClass().getResourceAsStream("/data.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + os + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + os + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                int i = 0;
                for (EachRegionNumberDTO eo : eachRegionNumberDTOS) {
                    if (i == 0 && type.equalsIgnoreCase("VISA")) {
                        sheet.addCell(new Label(1, i, "签证项目", cellFormat));
                        sheet.addCell(new Label(11, i, "CIS", cellFormat));
                        sheet.addCell(new Label(12, i, "青岛", cellFormat));
                        sheet.addCell(new Label(13, i, "北京", cellFormat));
                        sheet.addCell(new Label(14, i, "other", cellFormat));
                        i++;
                    }
                    if (i == 0 && type.equalsIgnoreCase("OVST")) {
                        sheet.addCell(new Label(1, i, "Institution Trading Name", cellFormat));
                        sheet.addCell(new Label(2, i, "Institution Name", cellFormat));
                        sheet.addCell(new Label(3, i, "总数", cellFormat));
                        sheet.addCell(new Label(4, i, "Sydney", cellFormat));
                        sheet.addCell(new Label(5, i, "Melbourne", cellFormat));
                        sheet.addCell(new Label(6, i, "Brisbane", cellFormat));
                        sheet.addCell(new Label(7, i, "Adelaide", cellFormat));
                        sheet.addCell(new Label(8, i, "Hobart", cellFormat));
                        sheet.addCell(new Label(9, i, "Canberra", cellFormat));
                        sheet.addCell(new Label(10, i, "攻坚部", cellFormat));
                        sheet.addCell(new Label(11, i, "CIS", cellFormat));
                        sheet.addCell(new Label(12, i, "青岛", cellFormat));
                        sheet.addCell(new Label(13, i, "北京", cellFormat));
                        sheet.addCell(new Label(14, i, "other", cellFormat));
                        i++;
                    }
                    if (i == 0 && type.equalsIgnoreCase("ZX")) {
                        sheet.addCell(new Label(1, i, "咨询服务", cellFormat));
                        i++;
                    }
                    sheet.addCell(new Label(0, i, i + "", cellFormat));
                    sheet.addCell(new Label(1, i, eo.getName(), cellFormat));
                    sheet.addCell(new Label(2, i, eo.getInstitutionName(), cellFormat));
                    sheet.addCell(new Label(3, i, eo.getTotal() + "", cellFormat));
                    sheet.addCell(new Label(4, i, eo.getSydney() + "", cellFormat));
                    sheet.addCell(new Label(5, i, eo.getMelbourne() + "", cellFormat));
                    sheet.addCell(new Label(6, i, eo.getBrisbane() + "", cellFormat));
                    sheet.addCell(new Label(7, i, eo.getAdelaide() + "", cellFormat));
                    sheet.addCell(new Label(8, i, eo.getHobart() + "", cellFormat));
                    sheet.addCell(new Label(9, i, eo.getCanberra() + "", cellFormat));
                    sheet.addCell(new Label(10, i, eo.getCrucial() + "", cellFormat));
                    sheet.addCell(new Label(11, i, eo.getCis() + "", cellFormat));
                    sheet.addCell(new Label(12, i, eo.getQD() + "", cellFormat));
                    sheet.addCell(new Label(13, i, eo.getBJ() + "", cellFormat));
                    sheet.addCell(new Label(14, i, eo.getOther() + "", cellFormat));
                    i++;
                }
                wbe.write();
                wbe.close();
            }
        } catch (Exception e) {
            e.printStackTrace();
            return;
        } finally {

        }
    }


    @RequestMapping(value = "/downExcel_V2", method = RequestMethod.GET)
    @ResponseBody
    public Response<String> downExcel_V2(@RequestParam(value = "type") String type,
                          @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                          @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                          @RequestParam(value = "subject", required = false) String subject,
                          @RequestParam(value = "regionId", required = false) String regionId,HttpServletRequest request,
                          HttpServletResponse response) {

        try {
            super.setGetHeader(response);
            List<EachRegionNumberDTO> eachRegionNumberDTOS = new ArrayList<>();
            if (StringUtil.isEmpty(subject)) // 导出签证/留学各个项目各个地区的个数
                eachRegionNumberDTOS = serviceOrderService.listServiceOrderGroupByForRegion(type,
                        startOfficialApprovalDate, endOfficialApprovalDate, Integer.valueOf(regionId));
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (StringUtil.isNotEmpty(subject)) {
                List<EachSubjectCountDTO> eachSubjectCountDTOS = serviceOrderService
                        .eachSubjectCount(startOfficialApprovalDate, endOfficialApprovalDate);
                response.reset();// 清空输出流
                String tableName = "Subject";
                response.setHeader("Content-disposition",
                        "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
                response.setContentType("application/msexcel");

                OutputStream os = response.getOutputStream();
                Workbook wb;
                InputStream is;
                try {
                    is = this.getClass().getResourceAsStream("/SubjectTemplate.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + os + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + os + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                int i = 0;
                for (EachSubjectCountDTO each : eachSubjectCountDTOS) {
                    sheet.addCell(new Label(0, i, " 学校名称 ", cellFormat));
                    sheet.addCell(new Label(1, i, each.getName(), cellFormat));
                    sheet.addCell(new Label(0, i + 1, " 申请数量 ", cellFormat));
                    sheet.addCell(new Label(1, i + 1, each.getTotal() + "", cellFormat));
                    List<EachSubjectCountDTO.Subject> subjects = each.getSubject();
                    int n = 2;
                    for (EachSubjectCountDTO.Subject sub : subjects) {
                        sheet.addCell(new Label(n, i, sub.getSubjectName(), cellFormat));
                        sheet.addCell(new Label(n, i + 1, sub.getNumber() + "", cellFormat));
                        n++;
                    }
                    i += 2;
                }
                wbe.write();
                wbe.close();
                return null;
            }


            if (StringUtil.isNotEmpty(regionId) && Integer.valueOf(regionId) > 0) {
                Map<String, List<EachRegionNumberDTO>> eachRegionNumberDTOMap = new HashMap<>();
                if ("VISA".equalsIgnoreCase(type)) {
                    eachRegionNumberDTOMap = eachRegionNumberDTOS.stream().collect(Collectors.groupingBy(EachRegionNumberDTO::getCode));
                }
                if ("OVST".equalsIgnoreCase(type)) {
                    eachRegionNumberDTOMap = eachRegionNumberDTOS.stream().collect(Collectors.groupingBy(EachRegionNumberDTO::getServiceId));
                }
                    List<String> adviserDTOS = eachRegionNumberDTOS.stream().map(EachRegionNumberDTO::getAdviserName).distinct().collect(Collectors.toList());
                Map<String, List<EachRegionNumberDTO>> finalEachRegionNumberDTOMap = eachRegionNumberDTOMap;
                eachRegionNumberDTOMap.forEach((k, v) -> {
                        Map<String, EachRegionNumberDTO> collect = v.stream().collect(Collectors.toMap(EachRegionNumberDTO::getAdviserName, Function.identity()));
                        v = new ArrayList<>();
                        for (String adviserDTO : adviserDTOS) {
                            EachRegionNumberDTO eachRegionNumberDTO = new EachRegionNumberDTO();
                            eachRegionNumberDTO.setAdviserName(adviserDTO);
                            EachRegionNumberDTO eachRegionNumberDTOTmp = collect.get(adviserDTO);
                            eachRegionNumberDTO.setCount(0);
                            if (ObjectUtil.isNotNull(eachRegionNumberDTOTmp)) {
                                Integer count = eachRegionNumberDTOTmp.getCount();
                                eachRegionNumberDTO.setCount(count);

                                if (StringUtil.isNotEmpty(eachRegionNumberDTOTmp.getInstitutionTradingName())) {
                                    eachRegionNumberDTO.setInstitutionTradingName(eachRegionNumberDTOTmp.getInstitutionTradingName());
                                }
                                if (StringUtil.isNotEmpty(eachRegionNumberDTOTmp.getInstitutionName())) {
                                    eachRegionNumberDTO.setInstitutionName(eachRegionNumberDTOTmp.getInstitutionName());
                                }
                            }
                            v.add(eachRegionNumberDTO);
                        }
                        finalEachRegionNumberDTOMap.put(k, v);
                    });
                    // 获取token
                    Map<String, Object> tokenMap = wxWorkService.getToken(WXWorkAPI.SECRET_EXCEL);
                    if ((int)tokenMap.get("errcode") != 0){
                        throw  new RuntimeException( tokenMap.get("errmsg").toString());
                    }
                    String customerToken = (String) tokenMap.get("access_token");
                    // 创建表格
                    String setupExcelAccessToken = WXWorkAPI.SETUP_EXCEL.replace("ACCESS_TOKEN", customerToken);
                    final JSONObject[] parm = {new JSONObject()};
                    parm[0].put("doc_type", 4);
                    parm[0].put("doc_name", "ServiceOrderTemplate-" + sdf.format(new Date()));
//                    String[] userIds = {"XuShiYi"};
//                    parm[0].put("admin_users", userIds);
                    JSONObject setupExcelJsonObject = WXWorkAPI.sendPostBody_Map(setupExcelAccessToken, parm[0]);
                    String url = "";
                    AtomicInteger iCount = new AtomicInteger();
                    if ("0".equals(setupExcelJsonObject.get("errcode").toString())) {
                        url = setupExcelJsonObject.get("url").toString();
                        String docId = setupExcelJsonObject.get("docid").toString();
                        SetupExcelDO setupExcelDO = new SetupExcelDO();
                        setupExcelDO.setUrl(url);
                        setupExcelDO.setDocId(docId);
                        String informationExcelAccessToken = WXWorkAPI.INFORMATION_EXCEL.replace("ACCESS_TOKEN", customerToken);
                        parm[0] = new JSONObject();
                        parm[0].put("docid", docId);
                        JSONObject informationExcelJsonObject = WXWorkAPI.sendPostBody_Map(informationExcelAccessToken, parm[0]);
                        Map<String, List<EachRegionNumberDTO>> finalServiceOrderList = eachRegionNumberDTOMap;
                        Thread thread1 = new Thread(() -> {
                            try {
                                // 线程1的任务
                                if ("0".equals(informationExcelJsonObject.get("errcode").toString())) {
                                    JSONArray propertiesObjects = JSONArray.parseArray(JSONObject.toJSONString(informationExcelJsonObject.get("properties")));
                                    Iterator<Object> iterator = propertiesObjects.iterator();
                                    String sheetId = JSONObject.parseObject(iterator.next().toString()).get("sheet_id").toString();
                                    setupExcelDO.setSheetId(sheetId);
                                    int i = wxWorkService.addExcel(setupExcelDO);
                                    if (i > 0) {
                                        String redactExcelAccessToken = WXWorkAPI.REDACT_EXCEL.replace("ACCESS_TOKEN", customerToken);
                                        parm[0] = new JSONObject();
                                        parm[0].put("docid", docId);

                                        List<JSONObject> requests = new ArrayList<>();
                                        JSONObject requestsJson = new JSONObject();
                                        JSONObject updateRangeRequest = new JSONObject();
                                        JSONObject gridData = new JSONObject();
                                        final int[] count = {0};

                                        List<String> excelTitle = new ArrayList<>();
                                        excelTitle.add("排序");
                                        if ("VISA".equalsIgnoreCase(type)) {
                                            excelTitle.add("签证项目");
                                        }
                                        if ("OVST".equalsIgnoreCase(type)) {
                                            excelTitle.add("Institution Trading Name");
                                            excelTitle.add("Institution Name");
                                        }
                                        excelTitle.add("总数");
                                        for (String adviserDTO : adviserDTOS) {
                                            excelTitle.add(adviserDTO);
                                        }
                                        finalEachRegionNumberDTOMap.forEach((k, v) -> {
                                            if (count[0] == 0) {
                                                gridData.put("start_row", 0);
                                                gridData.put("start_column", 0);
                                                List<JSONObject> rows = new ArrayList<>();
                                                for (String title : excelTitle) {
                                                    JSONObject jsonObject = new JSONObject();
                                                    JSONObject text = new JSONObject();
                                                    text.put("text", title);
                                                    jsonObject.put("cell_value", text);
                                                    rows.add(jsonObject);
                                                }
                                                List<JSONObject> objects = new ArrayList<>();
                                                JSONObject rowsValue = new JSONObject();
                                                rowsValue.put("values", rows);
                                                objects.add(rowsValue);
                                                gridData.put("rows", objects);
                                                updateRangeRequest.put("sheet_id", sheetId);
                                                updateRangeRequest.put("grid_data", gridData);
                                                requestsJson.put("update_range_request", updateRangeRequest);
                                                requests.add(requestsJson);
                                                parm[0].put("requests", requests);
                                                count[0]++;
                                                WXWorkAPI.sendPostBody_Map(redactExcelAccessToken, parm[0]);
                                                parm[0] = new JSONObject();
                                                requests.remove(0);
                                            }
                                            parm[0].put("docid", docId);
                                            gridData.put("start_row", count[0]);
                                            gridData.put("start_column", 0);
                                            List<JSONObject> rows = buildTmp(k, v, iCount, type);
                                            iCount.getAndIncrement();
                                            List<JSONObject> objects = new ArrayList<>();
                                            JSONObject rowsValue = new JSONObject();
                                            rowsValue.put("values", rows);
                                            objects.add(rowsValue);
                                            gridData.put("rows", objects);
                                            updateRangeRequest.put("sheet_id", sheetId);
                                            updateRangeRequest.put("grid_data", gridData);
                                            requestsJson.put("update_range_request", updateRangeRequest);
                                            requests.add(requestsJson);
                                            parm[0].put("requests", requests);
                                            count[0]++;
                                            WXWorkAPI.sendPostBody_Map(redactExcelAccessToken, parm[0]);
                                            parm[0] = new JSONObject();
                                            requests.remove(0);
                                        });
                                    }
                                }
                            } catch (Exception e) {
                                // 处理异常，例如记录日志
                                e.printStackTrace();
                            }
                        });
                        thread1.start();
                    }
                // 使用StringBuilder来构建HTML字符串
                StringBuilder htmlBuilder = new StringBuilder();
                htmlBuilder.append("<a href=\"");
                htmlBuilder.append(url + "\""); // 插入链接的URL
                htmlBuilder.append(" target=\"_blank");
                htmlBuilder.append("\">");
                htmlBuilder.append("点击打开Excel链接"); // 插入链接的显示文本
                htmlBuilder.append("</a>");
                WXWorkAPI.sendShareLinkMsg(url, adminUserLoginInfo.getUsername(), "导出服务项目地区统计");
                return new Response<>(0, "生成Excel成功， excel链接为：" + htmlBuilder);
            } else {
                response.reset();// 清空输出流
                String tableName = "Information";
                response.setHeader("Content-disposition",
                        "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
                response.setContentType("application/msexcel");

                OutputStream os = response.getOutputStream();
                Workbook wb;
                InputStream is;
                try {
                    is = this.getClass().getResourceAsStream("/data.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + os + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + os + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                int i = 0;
                for (EachRegionNumberDTO eo : eachRegionNumberDTOS) {
                    if (i == 0 && type.equalsIgnoreCase("VISA")) {
                        sheet.addCell(new Label(1, i, "签证项目", cellFormat));
                        sheet.addCell(new Label(11, i, "CIS", cellFormat));
                        sheet.addCell(new Label(12, i, "青岛", cellFormat));
                        sheet.addCell(new Label(13, i, "北京", cellFormat));
                        sheet.addCell(new Label(14, i, "other", cellFormat));
                        i++;
                    }
                    if (i == 0 && type.equalsIgnoreCase("OVST")) {
                        sheet.addCell(new Label(1, i, "Institution Trading Name", cellFormat));
                        sheet.addCell(new Label(2, i, "Institution Name", cellFormat));
                        sheet.addCell(new Label(3, i, "总数", cellFormat));
                        sheet.addCell(new Label(4, i, "Sydney", cellFormat));
                        sheet.addCell(new Label(5, i, "Melbourne", cellFormat));
                        sheet.addCell(new Label(6, i, "Brisbane", cellFormat));
                        sheet.addCell(new Label(7, i, "Adelaide", cellFormat));
                        sheet.addCell(new Label(8, i, "Hobart", cellFormat));
                        sheet.addCell(new Label(9, i, "Canberra", cellFormat));
                        sheet.addCell(new Label(10, i, "攻坚部", cellFormat));
                        sheet.addCell(new Label(11, i, "CIS", cellFormat));
                        sheet.addCell(new Label(12, i, "青岛", cellFormat));
                        sheet.addCell(new Label(13, i, "北京", cellFormat));
                        sheet.addCell(new Label(14, i, "other", cellFormat));
                        i++;
                    }
                    if (i == 0 && type.equalsIgnoreCase("ZX")) {
                        sheet.addCell(new Label(1, i, "咨询服务", cellFormat));
                        i++;
                    }
                    sheet.addCell(new Label(0, i, i + "", cellFormat));
                    sheet.addCell(new Label(1, i, eo.getName(), cellFormat));
                    sheet.addCell(new Label(2, i, eo.getInstitutionName(), cellFormat));
                    sheet.addCell(new Label(3, i, eo.getTotal() + "", cellFormat));
                    sheet.addCell(new Label(4, i, eo.getSydney() + "", cellFormat));
                    sheet.addCell(new Label(5, i, eo.getMelbourne() + "", cellFormat));
                    sheet.addCell(new Label(6, i, eo.getBrisbane() + "", cellFormat));
                    sheet.addCell(new Label(7, i, eo.getAdelaide() + "", cellFormat));
                    sheet.addCell(new Label(8, i, eo.getHobart() + "", cellFormat));
                    sheet.addCell(new Label(9, i, eo.getCanberra() + "", cellFormat));
                    sheet.addCell(new Label(10, i, eo.getCrucial() + "", cellFormat));
                    sheet.addCell(new Label(11, i, eo.getCis() + "", cellFormat));
                    sheet.addCell(new Label(12, i, eo.getQD() + "", cellFormat));
                    sheet.addCell(new Label(13, i, eo.getBJ() + "", cellFormat));
                    sheet.addCell(new Label(14, i, eo.getOther() + "", cellFormat));
                    i++;
                }
                wbe.write();
                wbe.close();
            }
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
        return new Response<>(0, "生成Excel成功， excel链接为：");
    }


@GetMapping(value = "/down1")
    public void down1(@RequestParam(value = "type", required = false) String type,
                      @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                      @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                      @RequestParam(value = "isPay", required = false, defaultValue = "false") boolean isPay,
                      HttpServletRequest request, HttpServletResponse response) throws ServiceException {

        OutputStream os = null;
        Workbook wb = null;
        InputStream is = null;
        // jxl.write.WritableWorkbook wbe = null;

        List<ServiceOrderDTO> serviceOrderDTOS = serviceOrderService.listServiceOrder(type, null, null, null, null,
                null, null, null, null, startOfficialApprovalDate, endOfficialApprovalDate, null, null, null, null, null, null, null,
                null, null, null, null, null, null, 0, 0, false, 0, 9999, null, null, null, null, isPay, null, null, null, null, null, null, null, null);
        try {
            super.setGetHeader(response);
            response.reset();
            String tableName = "serviceOrder_VISA";
            response.setHeader("Content-disposition",
                    "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".xls");
            response.setContentType("application/msexcel");

            os = response.getOutputStream();
            try {
                is = this.getClass().getResourceAsStream("/blank.xls");
            } catch (Exception e) {
                throw new Exception("模版不存在");
            }
            try {
                wb = Workbook.getWorkbook(is);
            } catch (Exception e) {
                throw new Exception("模版格式不支持");
            }
            WorkbookSettings settings = new WorkbookSettings();
            settings.setWriteAccess(null);
            jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(os, wb, settings);

            if (wbe == null) {
                System.out.println("wbe is null !os=" + os + ",wb" + wb);
            } else {
                System.out.println("wbe not null !os=" + os + ",wb" + wb);
            }
            WritableSheet sheet = wbe.getSheet(0);
            WritableCellFormat cellFormat = new WritableCellFormat();
            int i = 0;
            for (ServiceOrderDTO so : serviceOrderDTOS) {
                if (i == 0) {
                    sheet.addCell(new Label(0, i, "提交审核时间", cellFormat));
                    sheet.addCell(new Label(1, i, "服务订单ID", cellFormat));
                    sheet.addCell(new Label(2, i, "服务项目", cellFormat));
                    sheet.addCell(new Label(3, i, "顾问名称", cellFormat));
                    sheet.addCell(new Label(4, i, "顾问地区", cellFormat));
                    sheet.addCell(new Label(5, i, "文案", cellFormat));
                    sheet.addCell(new Label(6, i, "MARA", cellFormat));
                    i++;
                }
                if (so.getParentId() > 0) {
                    ServiceOrderDTO serviceOrderParent = serviceOrderService.getServiceOrderById(so.getParentId());
                    if (serviceOrderParent.isPay())
                        continue;
                }
                sheet.addCell(new Label(0, i, sdf.format(so.getOfficialApprovalDate()), cellFormat));
                sheet.addCell(new Label(1, i, so.getId() + "", cellFormat));
                String str = "";
                if ("VISA".equalsIgnoreCase(so.getType())) {
                    if (so.getService() != null)
                        str = so.getService().getName() + so.getService().getCode();
                    if (so.getServicePackage() != null)
                        str = str + "-"
                                + ServicePackageTypeEnum.getServicePackageTypeComment(so.getServicePackage().getType());
                    if (so.getServiceAssessDO() != null)
                        str = str + "-" + so.getServiceAssessDO().getName();
                }
                if ("ZX".equalsIgnoreCase(so.getType())) {
                    str = "咨询 - " + so.getService().getCode();
                }
                if ("OVST".equalsIgnoreCase(so.getType())) {
                    // str = "留学 - " + so.getSchool().getName();
                    continue;
                }
                sheet.addCell(new Label(2, i, str, cellFormat));
                if (so.getAdviser() != null) {
                    sheet.addCell(new Label(3, i, so.getAdviser().getName(), cellFormat));
                    sheet.addCell(new Label(4, i, so.getAdviser().getRegionName(), cellFormat));
                }
                if (so.getOfficial() != null)
                    sheet.addCell(new Label(5, i, so.getOfficial().getName(), cellFormat));
                if (so.getMara() != null)
                    sheet.addCell(new Label(6, i, so.getMara().getName(), cellFormat));
                i++;
            }

            wbe.write();
            wbe.close();
        } catch (Exception e) {
            e.printStackTrace();
            return;
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (IOException e) {
                    e.printStackTrace();
                    System.out.println("os 关闭异常");
                }
            }
            if (wb != null)
                wb.close();
            if (is != null) {
                try {
                    is.close();
                } catch (IOException e) {
                    e.printStackTrace();
                    System.out.println("is 关闭异常");
                }
            }

        }
    }

    @RequestMapping(value = "/downAdviserOfRegionCaseCount")
    public void downAdviserOfRegionCaseCount(@RequestParam(value = "month", defaultValue = "1") int month,
                                             @RequestParam(value = "regionIds") String regionIds, HttpServletRequest request,
                                             HttpServletResponse response) {
        super.setGetHeader(response);
        List<String> typeList = ListUtil.buildArrayList("VISA", "OVST", "ZX");
        List<String> regionIdList = null;
        if (StringUtils.isNotEmpty(regionIds))
            regionIdList = Arrays.asList(regionIds.split(","));

        if (regionIdList == null)
            return;

        List<String> _regionIdList = new ArrayList<>();

        Workbook wb = null;
        InputStream is = null;
        ZipOutputStream zipos = null;
        try {
            response.reset();// 清空输出流
            String tableName = "Information";
            response.setHeader("Content-disposition",
                    "attachment; filename=" + new String(tableName.getBytes("GB2312"), "8859_1") + ".zip");
            response.setContentType("application/zip");

            zipos = new ZipOutputStream(response.getOutputStream());

            for (String regionId : regionIdList) {

                _regionIdList.add(regionId);
                List<AdviserServiceCountDTO> adviserServiceCountTs = serviceOrderService
                        .listServiceOrderToAnalysis(typeList, month, _regionIdList);

                ZipEntry zipEntryXtv = new ZipEntry(adviserServiceCountTs.get(0).getRegionName() + ".xls");
                zipos.putNextEntry(zipEntryXtv);
                try {
                    is = this.getClass().getResourceAsStream("/blank.xls");
                } catch (Exception e) {
                    throw new Exception("模版不存在");
                }
                try {
                    wb = Workbook.getWorkbook(is);
                } catch (Exception e) {
                    throw new Exception("模版格式不支持");
                }
                WorkbookSettings settings = new WorkbookSettings();
                settings.setWriteAccess(null);
                jxl.write.WritableWorkbook wbe = Workbook.createWorkbook(zipos, wb, settings);

                if (wbe == null) {
                    System.out.println("wbe is null !os=" + zipos + ",wb" + wb);
                } else {
                    System.out.println("wbe not null !os=" + zipos + ",wb" + wb);
                }
                WritableSheet sheet = wbe.getSheet(0);
                WritableCellFormat cellFormat = new WritableCellFormat();
                int i = 0;
                for (AdviserServiceCountDTO ascd : adviserServiceCountTs) {
                    sheet.addCell(new Label(0, i, ascd.getAdviserName(), cellFormat));
                    sheet.addCell(new Label(0, i + 1, "数量", cellFormat));
                    int j = 1;
                    for (AdviserServiceDetail detail : ascd.getDetails()) {
                        sheet.addCell(new Label(j, i, detail.getServiceName(), cellFormat));
                        sheet.addCell(new Label(j, i + 1, String.valueOf(detail.getCount()), cellFormat));
                        j++;
                    }
                    i += 2;
                }
                wbe.write();
                wbe.close();

                _regionIdList.clear();// 清空list
            }

            zipos.flush();

        } catch (Exception e) {
            e.printStackTrace();
            return;
        } finally {
            if (zipos != null) {
                try {
                    zipos.close();
                } catch (IOException e) {
                    e.printStackTrace();
                    System.out.println("zipos 关闭异常");
                }
            }
            if (wb != null)
                wb.close();
            if (is != null) {
                try {
                    is.close();
                } catch (IOException e) {
                    e.printStackTrace();
                    System.out.println("is 关闭异常");
                }
            }
        }
    }

    @RequestMapping(value = "/next_flow", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> nextFlow(@RequestParam(value = "id") int id,
                                              @RequestParam(value = "state") String state,
                                              @RequestParam(value = "subagencyId", required = false) String subagencyId,
                                              @RequestParam(value = "closedReason", required = false) String closedReason,
                                              @RequestParam(value = "refuseReason", required = false) String refuseReason,
                                              @RequestParam(value = "remarks", required = false) String remarks,
                                              @RequestParam(value = "stateMark", required = false) String stateMark, HttpServletRequest request,
                                              @RequestParam(value = "offerType", required = false) String offerType,
                                              @RequestParam(value = "offerUrl", required = false) String offerUrl,
                                              @RequestParam(value = "insuranceCompany", required = false) String insuranceCompany,
                                              @RequestParam(value = "hasInsurance", required = false) String hasInsurance,
                                              HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo == null)
            return new Response<ServiceOrderDTO>(1, "请先登录.", null);
        if (id <= 0)
            return new Response<ServiceOrderDTO>(1, "id不正确:" + id, null);
        ServiceOrderDTO serviceOrderDto;
        try {
            serviceOrderDto = serviceOrderManageService.getServiceOrderById(id);
            if (ObjectUtil.isNull(serviceOrderDto)) {
                return new Response<ServiceOrderDTO>(1, "服务订单不存在:" + id, null);
            }
            if ("COMPLETE".equals(state) && "OVST".equals(serviceOrderDto.getType()) && StringUtil.isEmpty(stateMark)) {
                if (StringUtil.isEmpty(offerType)) {
                    ServiceException se = new ServiceException(
                            "当前留学订单" + serviceOrderDto.getId() + "没有设置offer类型，请核实");
                    se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                    throw se;
                }
            }
            if ("PAID".equals(state) && "OVST".equals(serviceOrderDto.getType()) && StringUtil.isEmpty(stateMark) && !serviceOrderDto.isSettle()) {
                if (StringUtil.isEmpty(offerUrl)) {
                    ServiceException se = new ServiceException(
                            "当前留学订单" + serviceOrderDto.getId() + "没有上传Offer文件，请核实");
                    se.setCode(ErrorCodeEnum.PARAMETER_ERROR.code());
                    throw se;
                }
            }
            Node node = soNodeFactory.getNode(serviceOrderDto.getState());

            Context context = new Context();
            context.putParameter("serviceOrderId", id);
            context.putParameter("type", serviceOrderDto.getType());
            context.putParameter("state", state);
            context.putParameter("subagencyId", subagencyId);
            context.putParameter("closedReason", closedReason);
            context.putParameter("refuseReason", refuseReason);
            context.putParameter("remarks", remarks);
            context.putParameter("stateMark", stateMark);
            context.putParameter("ap", adminUserLoginInfo.getApList());
            context.putParameter("adminUserId", adminUserLoginInfo.getId());
            context.putParameter("offerType", offerType);
            context.putParameter("offerUrl", offerUrl);
            context.putParameter("insuranceCompany", insuranceCompany);
            context.putParameter("hasInsurance", hasInsurance);

            LOG.info("Flow API Log : " + context.toString());
            LOG.info("serviceOrderDto : " + serviceOrderDto);

            String[] nextNodeNames = node.nextNodeNames();
            if (nextNodeNames != null)
                if (Arrays.asList(nextNodeNames).contains(state))
                    node = soNodeFactory.getNode(state);
                else
                    return new Response<ServiceOrderDTO>(1,
                            StringUtil.merge("状态:", state, "不是合法状态. (", Arrays.toString(nextNodeNames), ")"), null);

            Workflow workflow = new Workflow("Service Order Work Flow", node, soNodeFactory);

            context = workflowStarter.process(workflow, context);

            if (context.getParameter("response") != null)
                return (Response<ServiceOrderDTO>) context.getParameter("response");
			else {
				// 发送消息到群聊PENGDING--->REVIEW
				if ("GW".equalsIgnoreCase(adminUserLoginInfo.getApList()) && !"ZX".equals(serviceOrderDto.getType())
						&& "REVIEW".equalsIgnoreCase(state)) {// 咨询不发群聊消息
					String token = token(request, "corp");
					LOG.info("发送群聊订单:" + serviceOrderDto.getId() + " . ACCESS_TOKEN: " + token);
					if (wxWorkService.sendMsg(serviceOrderDto.getId(), token)) {
						LOG.info(serviceOrderDto.getId() + " 订单群聊消息发送成功 . ACCESS_TOKEN:" + token);
					}

					if ("VISA".equals(serviceOrderDto.getType())) {// 签证创建群聊
						if (serviceOrderDto.getParentId() > 0) {
							if (wxWorkService.ChatDOByServiceOrderId(serviceOrderDto.getParentId()) == null) {
								// wxWorkService.createChat(id,token);//SIV，按照主订单创建
							}
						} else if (wxWorkService.ChatDOByServiceOrderId(id) == null) {
							// wxWorkService.createChat(id,token);//普通VISA，直接创建
						}
					}
				}
				if (!"ZX".equals(serviceOrderDto.getType()) || ObjectUtil.isNotNull(serviceOrderDto.getOfficial()))// 咨询服务不用发邮件提醒
					serviceOrderService.sendRemind(id, state); // 发送提醒邮件
				return new Response<ServiceOrderDTO>(0, id + "", null);
			}
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, "异常:" + e.getMessage(), null);
        }
    }

    /**
     * MARA 批量审核 暂且只能 MARA,SUPER
     *
     * @param idList
     * @param state
     * @param request
     * @param response
     * @return
     */
    @RequestMapping(value = "/next_flow2", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> next_flow2(@RequestParam(value = "idList") int idList[],
                                                @RequestParam(value = "state") String state,
                                                // @RequestParam(value = "subagencyId", required = false) String subagencyId,
                                                // @RequestParam(value = "closedReason", required = false) String closedReason,
                                                // @RequestParam(value = "refuseReason", required = false) String refuseReason,
                                                // @RequestParam(value = "remarks", required = false) String remarks,
                                                // @RequestParam(value = "stateMark", required = false) String stateMark,
                                                HttpServletRequest request, HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo == null || !"MA,SUPER".contains(adminUserLoginInfo.getApList()))
            return new Response<ServiceOrderDTO>(1, "No permission !", null);
        ServiceOrderDTO serviceOrderDto;
        try {
            for (int id : idList) {
                serviceOrderDto = serviceOrderService.getServiceOrderById(id);
                if (ObjectUtil.isNull(serviceOrderDto))
                    return new Response<ServiceOrderDTO>(1, "服务订单不存在:" + id, null);
                Node node = soNodeFactory.getNode(serviceOrderDto.getState());

                Context context = new Context();
                context.putParameter("serviceOrderId", id);
                context.putParameter("type", serviceOrderDto.getType());
                context.putParameter("state", state);
                context.putParameter("adminUserId", adminUserLoginInfo.getId());

                LOG.info("Flow API Log : " + context.toString());

                String[] nextNodeNames = node.nextNodeNames();
                if (nextNodeNames != null)
                    if (Arrays.asList(nextNodeNames).contains(state))
                        node = soNodeFactory.getNode(state);
                    else
                        return new Response<ServiceOrderDTO>(1, StringUtil.merge("佣金：", id, " ,状态:", state,
                                ",不是合法状态. (", Arrays.toString(nextNodeNames), ")"), null);

                Workflow workflow = new Workflow("Service Order Work Flow", node, soNodeFactory);

                context = workflowStarter.process(workflow, context);

                // 发送消息到群聊PENGDING--->REVIEW
                if ("GW".equalsIgnoreCase(adminUserLoginInfo.getApList()) && !"ZX".equals(serviceOrderDto.getType())
                        && "REVIEW".equalsIgnoreCase(state)) {// 咨询不发群聊消息
                    String token = token(request, "corp");
                    LOG.info("发送群聊订单:" + serviceOrderDto.getId() + " . ACCESS_TOKEN: " + token);
                    if (wxWorkService.sendMsg(serviceOrderDto.getId(), token)) {
                        LOG.info(serviceOrderDto.getId() + " 订单群聊消息发送成功 . ACCESS_TOKEN:" + token);
                    }
                }

                if (context.getParameter("response") != null)
                    return (Response<ServiceOrderDTO>) context.getParameter("response");
                else {
                    if (!"ZX".equals(serviceOrderDto.getType()))// 咨询服务不用发邮件提醒
                        serviceOrderService.sendRemind(id, state); // 发送提醒邮件
                }
            }
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, "异常:" + e.getMessage(), null);
        }
        return new Response<ServiceOrderDTO>(0, "success", null);

    }

    @RequestMapping(value = "/updateStateByList", method = RequestMethod.POST)
    @ResponseBody
    public Response<ServiceOrderDTO> updateStateByList(@RequestParam(value = "idList") int idList[],
                                                       @RequestParam(value = "state") String state,
                                                       // @RequestParam(value = "subagencyId", required = false) String subagencyId,
                                                       // @RequestParam(value = "closedReason", required = false) String closedReason,
                                                       // @RequestParam(value = "refuseReason", required = false) String refuseReason,
                                                       // @RequestParam(value = "remarks", required = false) String remarks,
                                                       // @RequestParam(value = "stateMark", required = false) String stateMark,
                                                       HttpServletRequest request, HttpServletResponse response) {
        AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
        if (adminUserLoginInfo == null || !"WA,SUPER".contains(adminUserLoginInfo.getApList()))
            return new Response<ServiceOrderDTO>(1, "No permission !", null);
        ServiceOrderDTO serviceOrderDto;
        try {
            if (state.equals("APPLY")) {
                List<Integer> list = new ArrayList<>();
                List<VisaDTO> visaList = new ArrayList<>();
                for (int id : idList) {
                    ServiceOrderDTO serviceOrder = serviceOrderService.getServiceOrderById(id);
                    if (serviceOrder.getParentId() != 0 || serviceOrder.getApplicantParentId() != 0)
                        visaList = visaService.listVisaByServiceOrderId((serviceOrder.getParentId() == 0 ? serviceOrder.getApplicantParentId() : serviceOrder.getParentId()));
                    else
                        visaList = visaService.listVisaByServiceOrderId(serviceOrder.getId());
                    for (VisaDTO visaDTO : visaList) {
                        if (visaDTO.getState().equals("PENDING")) {
                            list.add(id);
                        }
                    }
                }
                if (list.size() > 0)
                    return new Response<ServiceOrderDTO>(1, "以下订单尾款未支付请联系顾问后再继续操作:" + list, null);
            }
            for (int id : idList) {
                serviceOrderDto = serviceOrderService.getServiceOrderById(id);
                if (ObjectUtil.isNull(serviceOrderDto))
                    return new Response<ServiceOrderDTO>(1, "服务订单不存在:" + id, null);
                Node node = soNodeFactory.getNode(serviceOrderDto.getState());
                Context context = new Context();
                context.putParameter("serviceOrderId", id);
                context.putParameter("type", serviceOrderDto.getType());
                context.putParameter("state", state);
                context.putParameter("adminUserId", adminUserLoginInfo.getId());
                context.putParameter("ap", adminUserLoginInfo.getApList());

                LOG.info("Flow API Log : " + context.toString());

                String[] nextNodeNames = node.nextNodeNames();
                if (nextNodeNames != null)
                    if (Arrays.asList(nextNodeNames).contains(state))
                        node = soNodeFactory.getNode(state);
                    else
                        return new Response<ServiceOrderDTO>(1, StringUtil.merge(id, " ,状态:", state,
                                ",不是合法状态. (", Arrays.toString(nextNodeNames), ")"), null);

                Workflow workflow = new Workflow("Service Order Work Flow", node, soNodeFactory);
                context = workflowStarter.process(workflow, context);
                if (!"OVST".equals(serviceOrderDto.getType()) && ("APPLY".equals(state) || "COMPLETE".equals(state))) {
                    visaOfficialController.add(String.valueOf(serviceOrderDto.getUserId()), null, null, String.valueOf(serviceOrderDto.getReceiveTypeId()), serviceOrderDto.getReceiveDate() == null ? null : String.valueOf(serviceOrderDto.getReceiveDate().getTime()),
                            String.valueOf(serviceOrderDto.getServiceId()), id, serviceOrderDto.getInstallment(), serviceOrderDto.getPaymentVoucherImageUrl1(), serviceOrderDto.getPaymentVoucherImageUrl2(),
                            serviceOrderDto.getPaymentVoucherImageUrl3(), serviceOrderDto.getPaymentVoucherImageUrl4(), serviceOrderDto.getPaymentVoucherImageUrl5(), serviceOrderDto.getVisaVoucherImageUrl(),
                            String.valueOf(serviceOrderDto.getReceivable()), String.valueOf(serviceOrderDto.getReceived()), String.valueOf(serviceOrderDto.getPerAmount()), String.valueOf(serviceOrderDto.getAmount()), serviceOrderDto.getCurrency(),
                             String.valueOf(serviceOrderDto.getExchangeRate()), null, String.valueOf(serviceOrderDto.getAdviserId()), String.valueOf(serviceOrderDto.getMaraId()), String.valueOf(serviceOrderDto.getOfficialId()), serviceOrderDto.getCompletionPhase(), serviceOrderDto.getRemarks(),
                            serviceOrderDto.getVerifyCode(), request, response);
                }
            }
        } catch (ServiceException e) {
            return new Response<ServiceOrderDTO>(1, "异常:" + e.getMessage(), null);
        }
        return new Response<ServiceOrderDTO>(0, "success", null);

    }

    @RequestMapping(value = "/updateForAD", method = RequestMethod.POST)
    @ResponseBody
    public Response<Integer> updateForAD(@RequestBody ServiceOrderDTO serviceOrderDto, HttpServletRequest request,
                                         HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && !"AD".equalsIgnoreCase(adminUserLoginInfo.getApList())))
                return new Response<Integer>(1, "仅限管理员修改.", 0);
            ServiceOrderDTO orderDto = serviceOrderService.getServiceOrderById(serviceOrderDto.getId());
//            if (orderDto.getState().equals("REVIEW") || orderDto.getState().equals("OREVIEW")
//                    || orderDto.getState().equals("PENDING")) {
                if (serviceOrderDto.getServiceId() > 0) { // 修改服务项目
					if (StringUtil.isEmpty(serviceOrderDto.getServiceAssessId())
							|| serviceOrderDto.getServiceId() != 24)
						serviceOrderDto.setServiceAssessId("0"); // 如果不是职业评估，则不修改职业
					final int assessId = Integer.parseInt(serviceOrderDto.getServiceAssessId());
                    if (orderDto.getApplicantParentId() == 0) { // 修改子服务订单
                        List<ServiceOrderDTO> orderList = serviceOrderService
                                .listServiceOrderByApplicantParentId(serviceOrderDto.getId());
                        if (!ListUtil.isEmpty(orderList)) {
//                            for (ServiceOrderDTO _cso : orderList) {
//                                if (!_cso.getState().equals("REVIEW") && !_cso.getState().equals("OREVIEW")
//                                        && !_cso.getState().equals("PENDING")) {
//                                    return new Response<Integer>(1,
//                                            StringUtil.merge("修改失败,子订单不存在资料待审核或资料审核中状态.(ID:", _cso.getId(), ")"), null);
//                                }
//                            }
							orderList.forEach(cso -> {
								try {
									serviceOrderService.updateServiceOrderService(cso.getId(),
											serviceOrderDto.getServiceId(), assessId);
									updateVisaServiceForAD(cso, serviceOrderDto.getServiceId());
								} catch (ServiceException e) {
									LOG.error(StringUtil.merge("子服务订单(", cso.getId(), ")服务项目修改失败:", e.getMessage()));
								}
							});
                        }
                    }
					serviceOrderService.updateServiceOrderService(serviceOrderDto.getId(),
							serviceOrderDto.getServiceId(), assessId);
                    updateVisaServiceForAD(orderDto, serviceOrderDto.getServiceId()); // 修改佣金订单
                    return new Response<>(0, "修改成功", null);
                } else if (serviceOrderDto.getSubagencyId() > 0) { // 修改Subagency
                    orderDto.setSubagencyId(serviceOrderDto.getSubagencyId());
                    if (serviceOrderService.updateServiceOrder(orderDto) > 0)
                        return new Response<>(0, "修改成功", null);
                    else
                        return new Response<Integer>(1, "修改失败.", null);
                } else if (serviceOrderDto.getCourseId() > 0) {
                    orderDto.setCourseId(serviceOrderDto.getCourseId());
                    commissionOrderService.updateCourseForService(orderDto.getId(), serviceOrderDto.getCourseId(), null);
                    if (serviceOrderService.updateServiceOrder(orderDto) > 0)
                        return new Response<>(0, "修改成功", null);
                    else
                        return new Response<Integer>(1, "修改失败.", null);
                } else
                    return new Response<Integer>(1, "修改失败,请检查参数.", null);
//            } else
//                return new Response<Integer>(1, "只允许修改未申请月奖订单.", null);
        } catch (ServiceException e) {
            return new Response<Integer>(1, "异常:" + e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/exportList", method = RequestMethod.GET)
    @ResponseBody
    public void exportList(@RequestParam(value = "id", required = false) Integer id,
                                                @RequestParam(value = "type", required = false) String type,
                                                @RequestParam(value = "state", required = false) String state,
                                                @RequestParam(value = "auditingState", required = false) String auditingState,
                                                @RequestParam(value = "reviewState", required = false) String reviewState,
                                                @RequestParam(value = "urgentState", required = false) String urgentState,
                                                @RequestParam(value = "startMaraApprovalDate", required = false) String startMaraApprovalDate,
                                                @RequestParam(value = "endMaraApprovalDate", required = false) String endMaraApprovalDate,
                                                @RequestParam(value = "startOfficialApprovalDate", required = false) String startOfficialApprovalDate,
                                                @RequestParam(value = "endOfficialApprovalDate", required = false) String endOfficialApprovalDate,
                                                @RequestParam(value = "startReadcommittedDate", required = false) String startReadcommittedDate,
                                                @RequestParam(value = "endReadcommittedDate", required = false) String endReadcommittedDate,
                                                @RequestParam(value = "startFinishDate", required = false) String startFinishDate,
                                                @RequestParam(value = "endFinishDate", required = false) String endFinishDate,
                                                @RequestParam(value = "regionId", required = false) Integer regionId,
                                                @RequestParam(value = "userId", required = false) Integer userId,
                                                @RequestParam(value = "userName", required = false) String userName,
                                                @RequestParam(value = "applicantName", required = false) String applicantName,
                                                @RequestParam(value = "maraId", required = false) Integer maraId,
                                                @RequestParam(value = "adviserId", required = false) Integer adviserId,
                                                @RequestParam(value = "officialId", required = false) Integer officialId,
                                                @RequestParam(value = "officialTagId", required = false) Integer officialTagId,
                                                @RequestParam(value = "isNotApproved", required = false) Boolean isNotApproved,
                                                @RequestParam(value = "serviceId", required = false) Integer serviceId,
                                                @RequestParam(value = "servicePackageId", required = false) Integer servicePackageId,
                                                @RequestParam(value = "schoolId", required = false) Integer schoolId,
                                                @RequestParam(value = "isSettle", required = false) Boolean isSettle,
                                                @RequestParam(value = "pageNum") int pageNum, @RequestParam(value = "pageSize") int pageSize,
                                                @RequestParam(value = "sorter", required = false) String sorter, HttpServletRequest request,
                                                HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            // 设置响应头
            response.setContentType("application/vnd.ms-excel");
            response.setCharacterEncoding("utf-8");
            // 设置防止中文名乱码
            Date date = new Date();
            SimpleDateFormat sd = new SimpleDateFormat("yyyy-MM-dd"); // 创建一个SimpleDateFormat类对象，指定日期格式为"yyyy/MM/dd HH:mm:ss"
            String formattedDateTmp = sd.format(date); // 将Date类对象转换为指定格式的字符串
            String filename = URLEncoder.encode("ServiceOrderExport-" + formattedDateTmp, "UTF-8");
            // 文件下载方式(附件下载还是在当前浏览器打开)
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-disposition", "attachment;filename=" +
                    filename + ".xlsx");
            // 查询要导出的数据
            ListResponse<List<ServiceOrderDTO>> listListResponse = this.listServiceOrder(id, type, state, auditingState, reviewState, urgentState, startMaraApprovalDate, endMaraApprovalDate,
                    startOfficialApprovalDate, endOfficialApprovalDate, startReadcommittedDate, endReadcommittedDate, startFinishDate, endFinishDate, regionId, null, userId,
                    userName, applicantName, maraId, adviserId, officialId, officialTagId, isNotApproved, serviceId, servicePackageId, schoolId, isSettle, null,
                    null, null, null, pageNum, pageSize, sorter, request, response);
            if (listListResponse.getMessage().equals("No permission !")) {
                throw new RuntimeException("当前用户未登录");
            }
            List<ServiceOrderDTO> data = listListResponse.getData();
            // 新建表格数据容器
            List<ServiceOrderExportDTO> serviceOrderExportDTOS = new ArrayList<>();
            data.forEach(e->{
                ServiceOrderExportDTO serviceOrderExportDTO = new ServiceOrderExportDTO();
                serviceOrderExportDTO.setId(e.getId());
                if (ObjectUtil.isNotNull(e.getFinishDate())) {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss"); // 创建一个SimpleDateFormat类对象，指定日期格式为"yyyy/MM/dd HH:mm:ss"
                    String formattedDate = sdf.format(e.getFinishDate()); // 将Date类对象转换为指定格式的字符串
                    serviceOrderExportDTO.setFinishDate(formattedDate);
                }
                if (ObjectUtil.isNotNull(e.getOfficialApprovalDate())) {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss"); // 创建一个SimpleDateFormat类对象，指定日期格式为"yyyy/MM/dd HH:mm:ss"
                    String formattedDate = sdf.format(e.getOfficialApprovalDate()); // 将Date类对象转换为指定格式的字符串
                    serviceOrderExportDTO.setOfficialApprovalDate(formattedDate);
                }
                if (ObjectUtil.isNotNull(e.getReadcommittedDate())) {
                    SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss"); // 创建一个SimpleDateFormat类对象，指定日期格式为"yyyy/MM/dd HH:mm:ss"
                    String formattedDate = sdf.format(e.getReadcommittedDate()); // 将Date类对象转换为指定格式的字符串
                    serviceOrderExportDTO.setReadcommittedDate(formattedDate);
                }
                if (ObjectUtil.isNotNull(e.getUser())) {
                    if (StringUtils.isNotBlank(e.getUser().getName())) {
                        serviceOrderExportDTO.setUserName(e.getUser().getName());
                    }
                }
                if (ObjectUtil.isNotNull(e.getApplicant())) {
                    if (StringUtils.isNotBlank(e.getApplicant().getSurname())) {
                        serviceOrderExportDTO.setApplicantName(e.getApplicant().getSurname());
                    }
                }
                if (ObjectUtil.isNotNull(e.getApplicant())) {
                    if (ObjectUtil.isNotNull(e.getApplicant().getBirthday())) {
                        SimpleDateFormat sdf = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss"); // 创建一个SimpleDateFormat类对象，指定日期格式为"yyyy/MM/dd HH:mm:ss"
                        String formattedDate = sdf.format(e.getApplicant().getBirthday()); // 将Date类对象转换为指定格式的字符串
                        serviceOrderExportDTO.setApplicantBirthday(formattedDate);
                    }
                }
                if (ObjectUtil.isNotNull(e.getUser())) {
                    if (StringUtils.isNotBlank(e.getUser().getPhone())) {
                        serviceOrderExportDTO.setPhone(e.getUser().getPhone());
                    }
                }
                if (ObjectUtil.isNotNull(e.getAdviser())) {
                    if (StringUtils.isNotBlank(e.getAdviser().getName())) {
                        serviceOrderExportDTO.setAdviserName(e.getAdviser().getName());
                    }
                }
                if (ObjectUtil.isNotNull(e.getOfficial())) {
                    if (StringUtils.isNotBlank(e.getOfficial().getName())) {
                        serviceOrderExportDTO.setOfficialName(e.getOfficial().getName());
                    }
                }
                if (ObjectUtil.isNotNull(e.getMara())) {
                    if (StringUtils.isNotBlank(e.getMara().getName())) {
                        serviceOrderExportDTO.setMaraName(e.getMara().getName());
                    }
                }
                if (ObjectUtil.isNotNull(e.getService())) {
                    if (StringUtils.isNotBlank(e.getService().getName()) && StringUtils.isNotBlank(e.getService().getCode())) {
                        serviceOrderExportDTO.setServiceCodeAndName(e.getService().getName() + "-" + e.getService().getCode());
                    }
                }
                if (StringUtils.isNotBlank(e.getState())) {
                    String s = convertOrderStatus(e.getState());
                    if (s.equals("无状态")) {
                        System.out.println("无状态的数据为-------------" + e.getId());
                    }
                    serviceOrderExportDTO.setState(s);
                }
                serviceOrderExportDTOS.add(serviceOrderExportDTO);
            });
            // 写入数据到excel
            EasyExcel.write(response.getOutputStream(), ServiceOrderExportDTO.class)
                    .sheet("用户信息")
                    .doWrite(serviceOrderExportDTOS);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    // 用户支付信息：订单支付金额以及留学订单相关金额
    @RequestMapping(value = "/viewBalance", method = RequestMethod.GET)
    @ResponseBody
    public Response<ViewBalanceDTO> viewBalance(@RequestParam(value = "userId", required = false) Integer userId,HttpServletRequest request,
                            HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            if (userId == null || userId == 0) {
                throw new RuntimeException("当前用户不存在");
            }
            ViewBalanceDTO viewBalanceDTO = serviceOrderService.viewBalance(userId);
            return new Response<>(0, "查询成功", viewBalanceDTO);
        } catch (Exception e) {
            e.printStackTrace();
            return new Response<>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/reviewForAI", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> reviewForAI(@RequestParam(value = "serviceOrderId") Integer serviceOrderId,
                                        @RequestParam(value = "file") MultipartFile file,
                                        @RequestParam(value = "question") String question,
                                        HttpServletRequest request,
                                        HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            if (file == null || file.isEmpty()) {
                return new Response<>(1, "文件不能为空", null);
            }
            // 保存临时文件
            String originalFilename = file.getOriginalFilename();
            String suffix = originalFilename != null && originalFilename.contains(".")
                    ? originalFilename.substring(originalFilename.lastIndexOf(".")) : "";
            File tempFile = File.createTempFile("review_ai_", suffix);
            file.transferTo(tempFile);

            // 解析文件内容
            String fileContent;
            if (suffix.toLowerCase().endsWith(".pdf")) {
                fileContent = parsePdfToString(tempFile.getAbsolutePath());
            } else {
                fileContent = readTextFile(tempFile);
            }
            // 删除临时文件
            tempFile.delete();

            if (fileContent == null || fileContent.trim().isEmpty()) {
                return new Response<>(1, "文件内容为空", null);
            }

            // 调用DeepSeek
            URL realUrl = new URL("https://api.deepseek.com/v1/chat/completions");
            HttpURLConnection connection = (HttpURLConnection) realUrl.openConnection();
            connection.setRequestMethod("POST");
            connection.setDoInput(true);
            connection.setDoOutput(true);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + DEEPSEEK_API_KEY);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(60000);
            connection.connect();

            OutputStreamWriter writer = new OutputStreamWriter(connection.getOutputStream(), "UTF-8");

            JSONObject parm = new JSONObject();
            parm.put("model", "deepseek-chat");
            parm.put("stream", false);

            List<JSONObject> messages = new ArrayList<>();
            JSONObject userMsg = new JSONObject();
            userMsg.put("role", "user");
            userMsg.put("content", question + ",请用200字左右回复，并且在最后一行反馈结果，如果通过就显示：初审通过；不通过就显示：初审不通过。" + "\n" + fileContent);

            messages.add(userMsg);
            parm.put("messages", messages);

            writer.write(parm.toString());
            writer.flush();

            // 读取DeepSeek响应
            InputStream is = connection.getInputStream();
            BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            reader.close();
            connection.disconnect();

            // 解析结果
            String aiContent = "";
            JSONObject jsonResponse = JSONObject.parseObject(sb.toString());
            Object choices = jsonResponse.get("choices");
            if (choices instanceof List) {
                List<?> choicesList = (List<?>) choices;
                if (!choicesList.isEmpty()) {
                    JSONObject firstChoice = (JSONObject) choicesList.get(0);
                    JSONObject message = firstChoice.getJSONObject("message");
                    aiContent = message.getString("content");
                }
            }

            // 保存记录到数据库
            AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
            ReviewAIDO reviewAIDo = new ReviewAIDO();
            reviewAIDo.setServiceOrderId(serviceOrderId);
            reviewAIDo.setQuestion(question);
            reviewAIDo.setAdminUserId(adminUserLoginInfo != null ? adminUserLoginInfo.getId() : 0);
            reviewAIDo.setReviewResults(aiContent);
            serviceOrderManageService.addReviewAI(reviewAIDo);

            return new Response<>(0, "success", aiContent);
        } catch (Exception e) {
            log.error("reviewForAI error, serviceOrderId={}", serviceOrderId, e);
            return new Response<>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/getReviewAI", method = RequestMethod.GET)
    @ResponseBody
    public Response<ReviewAIDO> getReviewAI(@RequestParam(value = "id") int id,
                                            HttpServletRequest request,
                                            HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            ReviewAIDO reviewAIDO = serviceOrderManageService.getReviewAIById(id);
            if (reviewAIDO == null) {
                return new Response<>(1, "记录不存在", null);
            }
            return new Response<>(0, "success", reviewAIDO);
        } catch (Exception e) {
            log.error("getReviewAI error, id={}", id, e);
            return new Response<>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/listReviewAI", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse<List<ReviewAIDO>> listReviewAI(@RequestParam(value = "serviceOrderId", required = false) Integer serviceOrderId,
                                                       @RequestParam(value = "adminUserId", required = false) Integer adminUserId,
                                                       @RequestParam(value = "pageNum") int pageNum,
                                                       @RequestParam(value = "pageSize") int pageSize,
                                                       HttpServletRequest request,
                                                       HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            int total = serviceOrderManageService.countReviewAI(serviceOrderId, adminUserId);
            List<ReviewAIDO> list = serviceOrderManageService.listReviewAI(serviceOrderId, adminUserId, pageNum, pageSize);
            return new ListResponse<>(true, pageSize, total, list, "success");
        } catch (Exception e) {
            log.error("listReviewAI error", e);
            return new ListResponse<>(false, 0, 0, null, e.getMessage());
        }
    }

    @RequestMapping(value = "/updateReviewAI", method = RequestMethod.POST)
    @ResponseBody
    public Response<String> updateReviewAI(@RequestParam(value = "id") int id,
                                           @RequestParam(value = "question", required = false) String question,
                                           @RequestParam(value = "reviewResults", required = false) String reviewResults,
                                           HttpServletRequest request,
                                           HttpServletResponse response) {
        try {
            super.setPostHeader(response);
            ReviewAIDO reviewAIDO = serviceOrderManageService.getReviewAIById(id);
            if (reviewAIDO == null) {
                return new Response<>(1, "记录不存在", null);
            }
            if (question != null) {
                reviewAIDO.setQuestion(question);
            }
            if (reviewResults != null) {
                reviewAIDO.setReviewResults(reviewResults);
            }
            serviceOrderManageService.updateReviewAI(reviewAIDO);
            return new Response<>(0, "success", null);
        } catch (Exception e) {
            log.error("updateReviewAI error, id={}", id, e);
            return new Response<>(1, e.getMessage(), null);
        }
    }

    @RequestMapping(value = "/deleteReviewAI", method = RequestMethod.GET)
    @ResponseBody
    public Response<String> deleteReviewAI(@RequestParam(value = "id") int id,
                                           HttpServletRequest request,
                                           HttpServletResponse response) {
        try {
            super.setGetHeader(response);
            if (serviceOrderManageService.deleteReviewAIById(id) > 0) {
                return new Response<>(0, "success", null);
            }
            return new Response<>(1, "删除失败", null);
        } catch (Exception e) {
            log.error("deleteReviewAI error, id={}", id, e);
            return new Response<>(1, e.getMessage(), null);
        }
    }

    private String parsePdfToString(String filePath) throws IOException {
        File pdfFile = new File(filePath);
        if (!pdfFile.exists()) {
            throw new IOException("PDF文件不存在: " + filePath);
        }
        if (pdfFile.length() == 0) {
            return "[空文件]";
        }
        PDDocument document = null;
        try {
            document = PDDocument.load(pdfFile);
            if (document == null || document.getNumberOfPages() == 0) {
                return "[PDF无页面内容]";
            }
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            return text != null ? text.trim() : "[PDF无文本内容]";
        } catch (Exception e) {
            return "[PDF解析失败: " + e.getMessage() + "]";
        } finally {
            if (document != null) {
                try {
                    document.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private String readTextFile(File file) throws IOException {
        StringBuilder content = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append("\n");
            }
        }
        return content.toString();
    }

    // 转换订单状态
    private String convertOrderStatus(String state) {
        String stateName = null;
        switch (state) {
            case "PENDING":
                stateName = "待提交审核";
                break;
            case "REVIEW":
                stateName = "资料待审核";
                break;
            case "OREVIEW":
                stateName = "资料审核中";
                break;
            case "APPLY":
                stateName = "服务申请中";
                break;
            case "COMPLETE":
                stateName = "服务申请完成";
                break;
            case "FINISH":
                stateName = "资料审核完成";
                break;
            case "CLOSE":
                stateName = "关闭";
                break;
            case "RECEIVED":
                stateName = "已收款凭证已提交";
                break;
            case "PAID":
                stateName = "COE已下";
                break;
            case "WAIT":
                stateName = "已提交Mara审核";
                break;
            case "APPLY_FAILED":
                stateName = "申请失败";
                break;
            case "COMPLETE_FD":
                stateName = "财务转账完成";
                break;
            default:
                stateName = "无状态";
        }
        return stateName;
    }

    // 转换订单状态
    private String convertOvstOrderStatus(String state) {
        String stateName = null;
        switch (state) {
            case "PENDING":
                stateName = "待提交审核";
                break;
            case "REVIEW":
                stateName = "资料待审核";
                break;
            case "OREVIEW":
                stateName = "资料审核中";
                break;
            case "APPLY":
                stateName = "服务申请中";
                break;
            case "COMPLETE":
                stateName = "申请成功";
                break;
            case "FINISH":
                stateName = "完成-支付成功";
                break;
            case "CLOSE":
                stateName = "关闭";
                break;
            case "RECEIVED":
                stateName = "已收款凭证已提交";
                break;
            case "PAID":
                stateName = "COE已下";
                break;
            case "WAIT":
                stateName = "已提交Mara审核";
                break;
            case "APPLY_FAILED":
                stateName = "学校拒绝，申请失败";
                break;
            case "COMPLETE_FD":
                stateName = "财务转账完成";
                break;
            default:
                stateName = "无状态";
        }
        return stateName;
    }


    private void updateVisaServiceForAD(ServiceOrderDTO serviceOrderDto, int serviceId) throws ServiceException {
        if ("VISA".equalsIgnoreCase(serviceOrderDto.getType())) {
            List<VisaDTO> visaList = visaService.listVisaByServiceOrderId(serviceOrderDto.getId());
            VisaOfficialDTO byServiceOrderId = visaOfficialService.getByServiceOrderId(serviceOrderDto.getId());
            visaList.forEach(visaDto -> {
//                if (visaDto.getState().equals("REVIEW") || visaDto.getState().equals("PENDING")) {
                    visaDto.setServiceId(serviceId);
                    try {
                        visaService.updateVisa(visaDto);
                    } catch (ServiceException e) {
                        LOG.error(StringUtil.merge("签证订单(", visaDto.getId(), ")服务项目修改失败:", e.getMessage()));
                    }
//                } else
//                    LOG.error(StringUtil.merge("签证订单(", visaDto.getId(), ")服务项目修改失败:只允许修改未审核订单,而当前订单状态为",
//                            visaDto.getState()));
            });
            if (ObjectUtil.isNotNull(byServiceOrderId)) {
                byServiceOrderId.setServiceId(serviceId);
//                visaOfficialService.update(byServiceOrderId.getId(), null, null, null, serviceId);
                int i = visaOfficialService.deleteById(byServiceOrderId.getServiceOrderId());
                if (i > 0) {
                    visaOfficialService.addVisa(byServiceOrderId);
                }
            }
        }
    }

    private String getTypeStrOfServicePackageDTO(String type) {
        String servicepakageName;
        switch (type) {
            case "CA":
                servicepakageName = "职业评估";
                break;
            case "EOI":
                servicepakageName = "EOI";
                break;
            case "SA":
                servicepakageName = "学校申请";
                break;
            case "VA":
                servicepakageName = "签证申请";
                break;
            case "ZD":
                servicepakageName = "州担";
                break;
            case "MAT":
                servicepakageName = "Matrix";
                break;
            case "SBO":
                servicepakageName = "SBO";
                break;
            case "TM":
                servicepakageName = "提名";
                break;
            case "DB":
                servicepakageName = "担保";
                break;
            case "ROI":
                servicepakageName = "ROI";
                break;
            default:
                servicepakageName = null;
        }
        return servicepakageName;
    }

    public List<JSONObject> build(ServiceOrderDTO so) {
        List<JSONObject> rows = new ArrayList<>();

        JSONObject jsonObject = new JSONObject();
        JSONObject text = new JSONObject();
        text.put("text", String.valueOf(so.getId()));
        jsonObject.put("cell_value", text);
        rows.add(jsonObject);

        if (so.getGmtCreate() != null) {
            JSONObject jsonObject1 = new JSONObject();
            JSONObject text1 = new JSONObject();
            text1.put("text", sdf.format(so.getGmtCreate()));
            jsonObject1.put("cell_value", text1);
            rows.add(jsonObject1);
        } else {
            JSONObject jsonObject1 = new JSONObject();
            JSONObject text1 = new JSONObject();
            text1.put("text", "");
            jsonObject1.put("cell_value", text1);
            rows.add(jsonObject1);
        }

        if (so.getOfficialApprovalDate() != null) {
            JSONObject jsonObject2 = new JSONObject();
            JSONObject text2 = new JSONObject();
            text2.put("text", sdf.format(so.getOfficialApprovalDate()));
            jsonObject2.put("cell_value", text2);
            rows.add(jsonObject2);
        } else {
            JSONObject jsonObject2 = new JSONObject();
            JSONObject text2 = new JSONObject();
            text2.put("text", "");
            jsonObject2.put("cell_value", text2);
            rows.add(jsonObject2);
        }

        if (so.getFinishDate() != null) {
            JSONObject jsonObject3 = new JSONObject();
            JSONObject text3 = new JSONObject();
            text3.put("text", sdf.format(so.getFinishDate()));
            jsonObject3.put("cell_value", text3);
            rows.add(jsonObject3);
        } else {
            JSONObject jsonObject3 = new JSONObject();
            JSONObject text3 = new JSONObject();
            text3.put("text", "");
            jsonObject3.put("cell_value", text3);
            rows.add(jsonObject3);
        }

        if (so.getReadcommittedDate() != null) {
            JSONObject jsonObject4 = new JSONObject();
            JSONObject text4 = new JSONObject();
            text4.put("text", sdf.format(so.getReadcommittedDate()));
            jsonObject4.put("cell_value", text4);
            rows.add(jsonObject4);
        } else {
            JSONObject jsonObject4 = new JSONObject();
            JSONObject text4 = new JSONObject();
            text4.put("text", "");
            jsonObject4.put("cell_value", text4);
            rows.add(jsonObject4);
        }

        JSONObject jsonObject5 = new JSONObject();
        JSONObject text5 = new JSONObject();
        text5.put("text", String.valueOf(so.getUserId()));
        jsonObject5.put("cell_value", text5);
        rows.add(jsonObject5);

        if (so.getUser() != null) {
            JSONObject jsonObject6 = new JSONObject();
            JSONObject text6 = new JSONObject();
            text6.put("text", so.getUser().getName());
            jsonObject6.put("cell_value", text6);
            rows.add(jsonObject6);

            JSONObject jsonObject7 = new JSONObject();
            JSONObject text7 = new JSONObject();
            text7.put("text", sdf.format(so.getUser().getBirthday()));
            jsonObject7.put("cell_value", text7);
            rows.add(jsonObject7);

            JSONObject jsonObject8 = new JSONObject();
            JSONObject text8 = new JSONObject();
            text8.put("text", so.getUser().getPhone());
            jsonObject8.put("cell_value", text8);
            rows.add(jsonObject8);
        } else {
            JSONObject jsonObject6 = new JSONObject();
            JSONObject text6 = new JSONObject();
            text6.put("text", "");
            jsonObject6.put("cell_value", text6);
            rows.add(jsonObject6);

            JSONObject jsonObject7 = new JSONObject();
            JSONObject text7 = new JSONObject();
            text7.put("text", "");
            jsonObject7.put("cell_value", text7);
            rows.add(jsonObject7);

            JSONObject jsonObject8 = new JSONObject();
            JSONObject text8 = new JSONObject();
            text8.put("text", "");
            jsonObject8.put("cell_value", text8);
            rows.add(jsonObject8);
        }

        if (so.getApplicant() != null) {
            JSONObject jsonObject9 = new JSONObject();
            JSONObject text9 = new JSONObject();
            text9.put("text", String.valueOf(so.getApplicantId()));
            jsonObject9.put("cell_value", text9);
            rows.add(jsonObject9);

            JSONObject jsonObject10 = new JSONObject();
            JSONObject text10 = new JSONObject();
            text10.put("text",so.getApplicant().getFirstname() + " " + so.getApplicant().getSurname());
            jsonObject10.put("cell_value", text10);
            rows.add(jsonObject10);
        } else {
            JSONObject jsonObject9 = new JSONObject();
            JSONObject text9 = new JSONObject();
            text9.put("text", "");
            jsonObject9.put("cell_value", text9);
            rows.add(jsonObject9);

            JSONObject jsonObject10 = new JSONObject();
            JSONObject text10 = new JSONObject();
            text10.put("text","");
            jsonObject10.put("cell_value", text10);
            rows.add(jsonObject10);
        }

        if (so.getAdviser() != null) {
            JSONObject jsonObject11 = new JSONObject();
            JSONObject text11 = new JSONObject();
            text11.put("text",so.getAdviser().getName());
            jsonObject11.put("cell_value", text11);
            rows.add(jsonObject11);
        } else {
            JSONObject jsonObject11 = new JSONObject();
            JSONObject text11 = new JSONObject();
            text11.put("text", "");
            jsonObject11.put("cell_value", text11);
            rows.add(jsonObject11);
        }

        if (so.getMara() != null) {
            JSONObject jsonObject12 = new JSONObject();
            JSONObject text12 = new JSONObject();
            text12.put("text",so.getMara().getName());
            jsonObject12.put("cell_value", text12);
            rows.add(jsonObject12);
        } else {
            JSONObject jsonObject12 = new JSONObject();
            JSONObject text12 = new JSONObject();
            text12.put("text", "");
            jsonObject12.put("cell_value", text12);
            rows.add(jsonObject12);
        }

        if (so.getOfficial() != null) {
            JSONObject jsonObject13 = new JSONObject();
            JSONObject text13 = new JSONObject();
            text13.put("text",so.getOfficial().getName());
            jsonObject13.put("cell_value", text13);
            rows.add(jsonObject13);
        } else {
            JSONObject jsonObject13 = new JSONObject();
            JSONObject text13 = new JSONObject();
            text13.put("text", "");
            jsonObject13.put("cell_value", text13);
            rows.add(jsonObject13);
        }

        if (so.getService() != null && !"ZX".equalsIgnoreCase(so.getType())) {
            String servicepakageName = "";
            String tmp = "";
            if (so.getServicePackage() != null) {
                String servicePackagetype = so.getServicePackage().getType();
                servicepakageName = getTypeStrOfServicePackageDTO(servicePackagetype);
                tmp = "-";
            }
            if (so.getServiceAssessId() == null) {
                JSONObject jsonObject14 = new JSONObject();
                JSONObject text14 = new JSONObject();
                if ("雇主担保".equalsIgnoreCase(so.getService().getName())) {
                    text14.put("text",so.getService().getName() + "-" + so.getService().getCode() + tmp + servicepakageName);
                } else {
                    text14.put("text",so.getService().getName());
                }
                jsonObject14.put("cell_value", text14);
                rows.add(jsonObject14);

                JSONObject jsonObject15 = new JSONObject();
                JSONObject text15 = new JSONObject();
                text15.put("text",so.getService().getCode() + tmp + servicepakageName);
                jsonObject15.put("cell_value", text15);
                rows.add(jsonObject15);
            }
            if (so.getServiceAssessDO() != null) {
                JSONObject jsonObject14 = new JSONObject();
                JSONObject text14 = new JSONObject();
                text14.put("text",so.getService().getCode() + tmp + servicepakageName);
                jsonObject14.put("cell_value", text14);
                rows.add(jsonObject14);

                JSONObject jsonObject15 = new JSONObject();
                JSONObject text15 = new JSONObject();
                text15.put("text",so.getService().getCode() + " - " + so.getServiceAssessDO().getName());
                jsonObject15.put("cell_value", text15);
                rows.add(jsonObject15);
            }

        }
        if (so.getSchool() != null) {
            JSONObject jsonObject14 = new JSONObject();
            JSONObject text14 = new JSONObject();
            text14.put("text"," 留学 ");
            jsonObject14.put("cell_value", text14);
            rows.add(jsonObject14);

            JSONObject jsonObject15 = new JSONObject();
            JSONObject text15 = new JSONObject();
            text15.put("text",so.getSchool().getName());
            jsonObject15.put("cell_value", text15);
            rows.add(jsonObject15);
        } else if (so.getSchoolInstitutionListDTO() != null) {
            JSONObject jsonObject14 = new JSONObject();
            JSONObject text14 = new JSONObject();
            text14.put("text"," 留学 ");
            jsonObject14.put("cell_value", text14);
            rows.add(jsonObject14);

            JSONObject jsonObject15 = new JSONObject();
            JSONObject text15 = new JSONObject();
            text15.put("text",so.getSchoolInstitutionListDTO().getName() + "-"
                    + so.getSchoolInstitutionListDTO().getSchoolCourseDO().getCourseName());
            jsonObject15.put("cell_value", text15);
            rows.add(jsonObject15);
        }
        if ("ZX".equalsIgnoreCase(so.getType())) {
            JSONObject jsonObject14 = new JSONObject();
            JSONObject text14 = new JSONObject();
            text14.put("text"," 咨询 ");
            jsonObject14.put("cell_value", text14);
            rows.add(jsonObject14);

            JSONObject jsonObject15 = new JSONObject();
            JSONObject text15 = new JSONObject();
            text15.put("text",so.getService().getCode());
            jsonObject15.put("cell_value", text15);
            rows.add(jsonObject15);
        }
        if ("OVST".equals(so.getType())) {
            String s = convertOvstOrderStatus(so.getState());
            JSONObject jsonObject16 = new JSONObject();
            JSONObject text16 = new JSONObject();
            text16.put("text",s);
            jsonObject16.put("cell_value", text16);
            rows.add(jsonObject16);
        } else if (so.getType() == null) {
            JSONObject jsonObject16 = new JSONObject();
            JSONObject text16 = new JSONObject();
            text16.put("text", "");
            jsonObject16.put("cell_value", text16);
            rows.add(jsonObject16);
        } else {
            String s = convertOrderStatus(so.getState());
            JSONObject jsonObject16 = new JSONObject();
            JSONObject text16 = new JSONObject();
            text16.put("text",s);
            jsonObject16.put("cell_value", text16);
            rows.add(jsonObject16);
        }


        JSONObject jsonObject17 = new JSONObject();
        JSONObject text17 = new JSONObject();
        text17.put("text", String.valueOf(so.getRealPeopleNumber()));
        jsonObject17.put("cell_value", text17);
        rows.add(jsonObject17);

        if (so.getOfferType() != null) {
            JSONObject jsonObject18 = new JSONObject();
            JSONObject text18 = new JSONObject();
            text18.put("text", String.valueOf(so.getOfferType()));
            jsonObject18.put("cell_value", text18);
            rows.add(jsonObject18);
        } else {
            JSONObject jsonObject18 = new JSONObject();
            JSONObject text18 = new JSONObject();
            text18.put("text", "");
            jsonObject18.put("cell_value", text18);
            rows.add(jsonObject18);
        }

        if (so.getRemarks() != null) {
            JSONObject jsonObject19 = new JSONObject();
            JSONObject text19 = new JSONObject();
            text19.put("text",so.getRemarks());
            jsonObject19.put("cell_value", text19);
            rows.add(jsonObject19);
        } else {
            JSONObject jsonObject19 = new JSONObject();
            JSONObject text19 = new JSONObject();
            text19.put("text","");
            jsonObject19.put("cell_value", text19);
            rows.add(jsonObject19);
        }
        return rows;
    }

    public List<JSONObject> buildTmp(String k, List<EachRegionNumberDTO> v, AtomicInteger iCount, String type) {
        List<JSONObject> rows = new ArrayList<>();

        JSONObject jsonObject = new JSONObject();
        JSONObject text = new JSONObject();
        text.put("text", String.valueOf(iCount.get()));
        jsonObject.put("cell_value", text);
        rows.add(jsonObject);

        if ("VISA".equals(type)) {
            JSONObject jsonObject1 = new JSONObject();
            JSONObject text1 = new JSONObject();
            text1.put("text", k);
            jsonObject1.put("cell_value", text1);
            rows.add(jsonObject1);
        }

        if ("OVST".equals(type)) {
            String institutionTradingName = "";
            String institutionName = "";
            for (EachRegionNumberDTO eachRegionNumberDTO : v) {
                if (StringUtil.isNotEmpty(eachRegionNumberDTO.getInstitutionTradingName())) {
                    institutionTradingName = eachRegionNumberDTO.getInstitutionTradingName();
                }
                if (StringUtil.isNotEmpty(eachRegionNumberDTO.getInstitutionName())) {
                    institutionName = eachRegionNumberDTO.getInstitutionName();
                }
            }
            JSONObject jsonObject1 = new JSONObject();
            JSONObject text1 = new JSONObject();
            text1.put("text", institutionTradingName);
            jsonObject1.put("cell_value", text1);
            rows.add(jsonObject1);

            JSONObject jsonObject2 = new JSONObject();
            JSONObject text2 = new JSONObject();
            text2.put("text", institutionName);
            jsonObject2.put("cell_value", text2);
            rows.add(jsonObject2);
        }

        JSONObject jsonObject3 = new JSONObject();
        JSONObject text3 = new JSONObject();
        text3.put("text", String.valueOf(v.stream().mapToInt(EachRegionNumberDTO::getCount).sum()));
        jsonObject3.put("cell_value", text3);
        rows.add(jsonObject3);

        for (EachRegionNumberDTO eachRegionNumberDTO : v) {
            JSONObject jsonObject2 = new JSONObject();
            JSONObject text2 = new JSONObject();
            text2.put("text", String.valueOf(eachRegionNumberDTO.getCount()));
            if (eachRegionNumberDTO.getCount() == 0) {
                text2.put("text", "");
            }
            jsonObject2.put("cell_value", text2);
            rows.add(jsonObject2);
        }

        return rows;
    }

    public List<String> buildExlceTitle() {
        List<String> excelTitle = new ArrayList<>();
        excelTitle.add("备注");
        excelTitle.add("是否购买保险");
        excelTitle.add("offer类型");
        excelTitle.add("计数");
        excelTitle.add("状态");
        excelTitle.add("项目代号/学校");
        excelTitle.add("服务名称");
        excelTitle.add("文案");
        excelTitle.add("MARA");
        excelTitle.add("所属顾问");
        excelTitle.add("申请人姓名");
        excelTitle.add("申请人ID");
        excelTitle.add("手机号码");
        excelTitle.add("生日");
        excelTitle.add("客户姓名");
        excelTitle.add("客户ID");
        excelTitle.add("提交申请时间");
        excelTitle.add("办理完成日期");
        excelTitle.add("提交审核时间");
        excelTitle.add("创建时间");
        excelTitle.add("ID");
        return excelTitle;
    }

    public JSONObject buileExcelJsonObject(ServiceOrderDTO so) {
        List<JSONObject> jsonObjectFILEDTITLEList = new ArrayList<>();
        JSONObject jsonObjectFILEDTITLE = new JSONObject();
        // id
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObject.put("text", String.valueOf(so.getId()));
        jsonObject.put("style", 1);
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("ID", jsonObjectFILEDTITLEList);
        // 创建时间
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        if (so.getGmtCreate() != null) {
            jsonObject.put("text", sdf.format(so.getGmtCreate()));
        } else {
            jsonObject.put("text", "");
        }
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("创建时间", jsonObjectFILEDTITLEList);
        // 提交审核时间
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        if (so.getOfficialApprovalDate() != null) {
            jsonObject.put("text", sdf.format(so.getOfficialApprovalDate()));
        } else {
            jsonObject.put("text", "");
        }
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("提交审核时间", jsonObjectFILEDTITLEList);
        // 办理完成时间
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        if (so.getFinishDate() != null) {
            jsonObject.put("text", sdf.format(so.getFinishDate()));
        } else {
            jsonObject.put("text", "");
        }
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("办理完成日期", jsonObjectFILEDTITLEList);
        // 提交申请时间
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        if (so.getReadcommittedDate() != null) {
            jsonObject.put("text", sdf.format(so.getReadcommittedDate()));
        } else {
            jsonObject.put("text", "");
        }
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("提交申请时间", jsonObjectFILEDTITLEList);
        // 客户id
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        jsonObject.put("text", String.valueOf(so.getUserId()));
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("客户ID", jsonObjectFILEDTITLEList);
        // 客户姓名 生日 手机号码
        if (so.getUser() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getUser().getName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("客户姓名", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", sdf.format(so.getUser().getBirthday()));
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("生日", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getUser().getPhone());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("手机号码", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("客户姓名", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("生日", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("手机号码", jsonObjectFILEDTITLEList);
        }
        // 申请人id 申请人姓名
        if (so.getApplicant() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", String.valueOf(so.getApplicantId()));
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("申请人ID", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getApplicant().getFirstname() + "" + so.getApplicant().getSurname());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("申请人姓名", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("申请人ID", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("申请人姓名", jsonObjectFILEDTITLEList);
        }
        // 所属顾问
        if (so.getAdviser() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getAdviser().getName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("所属顾问", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("所属顾问", jsonObjectFILEDTITLEList);
        }
        // MARA
        if (so.getMara() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getMara().getName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("MARA", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("MARA", jsonObjectFILEDTITLEList);
        }
        // 文案
        if (so.getOfficial() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getOfficial().getName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("文案", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("文案", jsonObjectFILEDTITLEList);
        }
        // 服务名称   项目代号/学校
        if (so.getService() != null && !"ZX".equalsIgnoreCase(so.getType())) {
            String servicepakageName = "";
            String tmp = "";
            if (so.getServicePackage() != null) {
                String servicePackagetype = so.getServicePackage().getType();
                servicepakageName = getTypeStrOfServicePackageDTO(servicePackagetype);
                tmp = "-";
            }
            if (so.getServiceAssessId() == null) {
                jsonObject = new JSONObject();
                jsonObject.put("type", "text");
                jsonObjectFILEDTITLEList = new ArrayList<>();
                jsonObject.put("text", so.getService().getName());
                jsonObjectFILEDTITLEList.add(jsonObject);
                jsonObjectFILEDTITLE.put("服务名称", jsonObjectFILEDTITLEList);

                jsonObject = new JSONObject();
                jsonObject.put("type", "text");
                jsonObjectFILEDTITLEList = new ArrayList<>();
                jsonObject.put("text", so.getService().getCode() + tmp + servicepakageName);
                jsonObjectFILEDTITLEList.add(jsonObject);
                jsonObjectFILEDTITLE.put("项目代号/学校", jsonObjectFILEDTITLEList);
            }
            if (so.getServiceAssessDO() != null) {
                jsonObject = new JSONObject();
                jsonObject.put("type", "text");
                jsonObjectFILEDTITLEList = new ArrayList<>();
                jsonObject.put("text", so.getService().getCode() + tmp + servicepakageName);
                jsonObjectFILEDTITLEList.add(jsonObject);
                jsonObjectFILEDTITLE.put("服务名称", jsonObjectFILEDTITLEList);

                jsonObject = new JSONObject();
                jsonObject.put("type", "text");
                jsonObjectFILEDTITLEList = new ArrayList<>();
                jsonObject.put("text", so.getService().getCode() + " - " + so.getServiceAssessDO().getName());
                jsonObjectFILEDTITLEList.add(jsonObject);
                jsonObjectFILEDTITLE.put("项目代号/学校", jsonObjectFILEDTITLEList);
            }
        }

        if (so.getSchool() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", " 留学 ");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("服务名称", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getSchool().getName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("项目代号/学校", jsonObjectFILEDTITLEList);
        } else if (so.getSchoolInstitutionListDTO() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", " 留学 ");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("服务名称", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getSchoolInstitutionListDTO().getName() + "-"
                    + so.getSchoolInstitutionListDTO().getSchoolCourseDO().getCourseName());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("项目代号/学校", jsonObjectFILEDTITLEList);
        }

        if ("ZX".equalsIgnoreCase(so.getType())) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", " 咨询 ");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("服务名称", jsonObjectFILEDTITLEList);

            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getService().getCode());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("项目代号/学校", jsonObjectFILEDTITLEList);
        }
        // 状态
        if ("OVST".equals(so.getType())) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", convertOvstOrderStatus(so.getState()));
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("状态", jsonObjectFILEDTITLEList);
        } else if (so.getType() == null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("状态", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", convertOvstOrderStatus(so.getState()));
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("状态", jsonObjectFILEDTITLEList);
        }

        // 计数
        jsonObject = new JSONObject();
        jsonObject.put("type", "text");
        jsonObjectFILEDTITLEList = new ArrayList<>();
        jsonObject.put("text", String.valueOf(so.getRealPeopleNumber()));
        jsonObjectFILEDTITLEList.add(jsonObject);
        jsonObjectFILEDTITLE.put("计数", jsonObjectFILEDTITLEList);

        // offer类型
        if (so.getOfferType() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getOfferType());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("offer类型", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("offer类型", jsonObjectFILEDTITLEList);
        }
        // 是否购买保险
        if (StringUtil.isNotEmpty(so.getIsInsuranceCompany())) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getIsInsuranceCompany().equalsIgnoreCase("0") ? "否" : "是");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("是否购买保险", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "否");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("是否购买保险", jsonObjectFILEDTITLEList);
        }
        // 备注
        if (so.getRemarks() != null) {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", so.getRemarks());
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("备注", jsonObjectFILEDTITLEList);
        } else {
            jsonObject = new JSONObject();
            jsonObject.put("type", "text");
            jsonObjectFILEDTITLEList = new ArrayList<>();
            jsonObject.put("text", "");
            jsonObjectFILEDTITLEList.add(jsonObject);
            jsonObjectFILEDTITLE.put("备注", jsonObjectFILEDTITLEList);
        }
        return jsonObjectFILEDTITLE;
    }

    // 文案地区判断
    public ServicePackagePriceV2DTO closeJugdNew(Integer officialId, ServicePackagePriceDO servicePackagePriceDO) throws ServiceException {
        // 判断文案结算方式
        ServicePackagePriceV2DTO servicePackagePriceV2DTO = new ServicePackagePriceV2DTO();
        OfficialDTO officialDO = officialService.getOfficialById(officialId);
        String rulerV2 = servicePackagePriceDO.getRulerV2();
        List<ServicePackagePriceV2DTO> servicePackagePriceV2DTOS = JSONArray.parseArray(rulerV2, ServicePackagePriceV2DTO.class);
        for (ServicePackagePriceV2DTO packagePriceV2DTO : servicePackagePriceV2DTOS) {
            String officialGrades = packagePriceV2DTO.getOfficialGrades();
            if (StringUtil.isNotEmpty(officialGrades)) {
                String[] split = officialGrades.split(",");
                if (Arrays.asList(split).contains(String.valueOf(officialDO.getGradeId()))) {
                    servicePackagePriceV2DTO = packagePriceV2DTO;
                }
            }
        }
        return servicePackagePriceV2DTO;
    }

    public Response<Integer> addServiceOrderForManage(ServiceOrderJsonRequest serviceOrderJsonRequest,
                                                      AdminUserLoginInfo adminUserLoginInfo,
                                                      boolean isUpdate) {
        try {
            Integer manageId = serviceOrderJsonRequest.getManageId();
            String type = serviceOrderJsonRequest.getType();
            String isPay = serviceOrderJsonRequest.getIsPay();
            String servicePackageIds = serviceOrderJsonRequest.getServicePackageIds();
            List<String> servicePackageIdListTmp = new ArrayList<>();
            List<String> servicePackageIdsEOIListT = new ArrayList<>();
            if (StringUtil.isNotEmpty(servicePackageIds)) {
                servicePackageIdListTmp = new ArrayList<>(Arrays.asList(servicePackageIds.split(",")));
            }
            if (!servicePackageIdListTmp.isEmpty()) {
                servicePackageIds = String.join(",", servicePackageIdListTmp.stream().map(String::valueOf).toArray(String[]::new));
            }
            String servicePackageIdsEOI = "";
//            List<String> servicePackageIdsEOIListT = serviceOrderJsonRequest.getServicePackageIdsEOI();
            String servicePackageIdsEOIs = serviceOrderJsonRequest.getServicePackageIdsEOI();
            if (StringUtil.isNotEmpty(servicePackageIdsEOIs)) {
                servicePackageIdsEOIListT = new ArrayList<>(Arrays.asList(servicePackageIdsEOIs.split(",")));
            }
            if (!servicePackageIdsEOIListT.isEmpty()) {
                servicePackageIdsEOI = String.join(",", servicePackageIdsEOIListT.stream().map(String::valueOf).toArray(String[]::new));
            }
            Integer peopleNumber = serviceOrderJsonRequest.getPeopleNumber();
            String peopleType = serviceOrderJsonRequest.getPeopleType();
            String peopleRemarks = serviceOrderJsonRequest.getPeopleRemarks();
            String serviceId = serviceOrderJsonRequest.getServiceId();
            Integer schoolId = serviceOrderJsonRequest.getSchoolId();
            Integer schoolInstitutionLocationId = serviceOrderJsonRequest.getSchoolInstitutionLocationId();
            String isSettle = serviceOrderJsonRequest.getIsSettle();
            Integer courseId = serviceOrderJsonRequest.getCourseId();
            Integer courseId2 = serviceOrderJsonRequest.getCourseId2();
            Integer courseId3 = serviceOrderJsonRequest.getCourseId3();
            Integer courseId4 = serviceOrderJsonRequest.getCourseId4();
            Integer courseId5 = serviceOrderJsonRequest.getCourseId5();
            String urgentState = serviceOrderJsonRequest.getUrgentState();
            String isDepositUser = serviceOrderJsonRequest.getIsDepositUser();
            String subagencyId = serviceOrderJsonRequest.getSubagencyId();
            String receiveTypeId = serviceOrderJsonRequest.getReceiveTypeId();
            String receiveDate = serviceOrderJsonRequest.getReceiveDate();
            String discount = serviceOrderJsonRequest.getDiscount();
            String received = serviceOrderJsonRequest.getReceived();
            String receivable = serviceOrderJsonRequest.getReceivable();
            Integer installment = serviceOrderJsonRequest.getInstallment();
            String paymentVoucherImageUrl1 = serviceOrderJsonRequest.getPaymentVoucherImageUrl1();
            String paymentVoucherImageUrl2 = serviceOrderJsonRequest.getPaymentVoucherImageUrl2();
            String paymentVoucherImageUrl3 = serviceOrderJsonRequest.getPaymentVoucherImageUrl3();
            String paymentVoucherImageUrl4 = serviceOrderJsonRequest.getPaymentVoucherImageUrl4();
            String paymentVoucherImageUrl5 = serviceOrderJsonRequest.getPaymentVoucherImageUrl5();
            String lowPriceImageUrl = serviceOrderJsonRequest.getLowPriceImageUrl();
            String perAmount = serviceOrderJsonRequest.getPerAmount();
            String amount = serviceOrderJsonRequest.getAmount();
            String expectAmount = serviceOrderJsonRequest.getExpectAmount();
            String currency = serviceOrderJsonRequest.getCurrency();
            String exchangeRate = serviceOrderJsonRequest.getExchangeRate();
            String gst = serviceOrderJsonRequest.getGst();
            String deductGst = serviceOrderJsonRequest.getDeductGst();
            String bonus = serviceOrderJsonRequest.getBonus();
            String userId = serviceOrderJsonRequest.getUserId();
            String maraId = serviceOrderJsonRequest.getMaraId();
            String adviserId = serviceOrderJsonRequest.getAdviserId();
            String officialId = serviceOrderJsonRequest.getOfficialId();
            String remarks = serviceOrderJsonRequest.getRemarks();
            String closedReason = serviceOrderJsonRequest.getClosedReason();
            String information = serviceOrderJsonRequest.getInformation();
            String isHistory = serviceOrderJsonRequest.getIsHistory();
            String nutCloud = serviceOrderJsonRequest.getNutCloud();
            String serviceAssessId = serviceOrderJsonRequest.getServiceAssessId();
            String serviceAssessCategoryId = serviceOrderJsonRequest.getServiceAssessCategoryId();
            String verifyCode = serviceOrderJsonRequest.getVerifyCode();
            String refNo = serviceOrderJsonRequest.getRefNo();
            String institutionTradingName = serviceOrderJsonRequest.getInstitutionTradingName();
            String institutionTradingName2 = serviceOrderJsonRequest.getInstitutionTradingName2();
            String institutionTradingName3 = serviceOrderJsonRequest.getInstitutionTradingName3();
            String institutionTradingName4 = serviceOrderJsonRequest.getInstitutionTradingName4();
            String institutionTradingName5 = serviceOrderJsonRequest.getInstitutionTradingName5();
            String expectTimeEnrollment = serviceOrderJsonRequest.getExpectTimeEnrollment();
            Boolean isApplyVisa = serviceOrderJsonRequest.getIsApplyVisa();
            Integer bindingOrderId = serviceOrderJsonRequest.getBindingOrderId();
            String visaNumber = serviceOrderJsonRequest.getVisaNumber();
            String scoreOptions = serviceOrderJsonRequest.getScoreOptions();
            String zeroScoreOptions = serviceOrderJsonRequest.getZeroScoreOptions();
            String scoreState = serviceOrderJsonRequest.getScoreState();
            String scoreMark = serviceOrderJsonRequest.getScoreMark();
            Integer schoolId2 = serviceOrderJsonRequest.getSchoolId2();
            Integer schoolId3 = serviceOrderJsonRequest.getSchoolId3();
            Integer schoolId4 = serviceOrderJsonRequest.getSchoolId4();
            Integer schoolId5 = serviceOrderJsonRequest.getSchoolId5();
            Integer schoolInstitutionLocationId2 = serviceOrderJsonRequest.getSchoolInstitutionLocationId2();
            Integer schoolInstitutionLocationId3 = serviceOrderJsonRequest.getSchoolInstitutionLocationId3();
            Integer schoolInstitutionLocationId4 = serviceOrderJsonRequest.getSchoolInstitutionLocationId4();
            Integer schoolInstitutionLocationId5 = serviceOrderJsonRequest.getSchoolInstitutionLocationId5();
            String serviceOrderApplicantListJson = serviceOrderJsonRequest.getServiceOrderApplicantList();
            String contractData = serviceOrderJsonRequest.getContractData();
            String applicantId = serviceOrderJsonRequest.getApplicantId();
            String eoiType = serviceOrderJsonRequest.getEoiType();
            String isCOE = serviceOrderJsonRequest.getIsCOE();
            String isCOE1 = serviceOrderJsonRequest.getIsCOE1();
            String isCOE2 = serviceOrderJsonRequest.getIsCOE2();
            String isCOE3 = serviceOrderJsonRequest.getIsCOE3();
            String isCOE4 = serviceOrderJsonRequest.getIsCOE4();
            String isCOE5 = serviceOrderJsonRequest.getIsCOE5();
            if (adminUserLoginInfo == null || (!"SUPERAD".equalsIgnoreCase(adminUserLoginInfo.getApList())
                    && !"GW".equalsIgnoreCase(adminUserLoginInfo.getApList())))
                return new Response<Integer>(1, "仅限顾问和超级管理员能创建服务订单.", 0);
            Integer recommendAdviserId = serviceOrderJsonRequest.getRecommendAdviserId();
            // 前端未选择推荐顾问时可能提交 0；将其视为未设置，订单推荐顾问保持为空。
            if (recommendAdviserId != null && recommendAdviserId == 0) {
                recommendAdviserId = null;
            }
            if (recommendAdviserId != null && recommendAdviserId > 0
                    && StringUtil.isNotEmpty(adviserId)
                    && recommendAdviserId == StringUtil.toInt(adviserId)) {
                return new Response<Integer>(1, "推荐顾问不能与订单顾问相同，请重新选择。", 0);
            }
            if (recommendAdviserId != null && (recommendAdviserId <= 0
                    || adviserDAO.getAdviserById(recommendAdviserId) == null)) {
                return new Response<Integer>(1, "推荐顾问不存在，请检查子订单recommendAdviserId。", 0);
            }
            ServiceOrderDTO serviceOrderDto = new ServiceOrderDTO();
            if (serviceOrderJsonRequest.getAssessmentInstitution() != null)
                serviceOrderDto.setAssessmentInstitution(serviceOrderJsonRequest.getAssessmentInstitution().trim());
            serviceOrderDto.setRecommendAdviserId(recommendAdviserId);
            if ("SIV".equalsIgnoreCase(type) || "NSV".equalsIgnoreCase(type)) {
                serviceOrderDto.setMaraId(Integer.parseInt(maraId));
                if (isPay.equalsIgnoreCase("false")) {
                    return new Response<Integer>(1, "打包签证及雇主担保不能选择未支付，请核实.", 0);
                }
            }
            if ("SIV".equalsIgnoreCase(type)) {
                serviceOrderDto.setServiceAssessId(serviceAssessId);
                String[] split = servicePackageIds.split(",");
                int count = 0;
                for (String s : split) {
                    ServicePackageDTO servicePackageDTO = servicePackageService.getById(Integer.valueOf(s));
                    String servicePackageDTOType = servicePackageDTO.getType();
                    if ("VA".equalsIgnoreCase(servicePackageDTOType) || "EOI".equalsIgnoreCase(servicePackageDTOType) || "MAT".equalsIgnoreCase(servicePackageDTOType)) {
                        count++;
                    }
                }
                if (count < 2) {
                    return new Response<Integer>(1, "打包签证服务必须包含签证以及EOI或者Matrix，请核实.", 0);
                }
            }

            serviceOrderDto.setCode(UUID.randomUUID().toString());
            if (StringUtil.isNotEmpty(type))
                serviceOrderDto.setType(type);
            serviceOrderDto.setPeopleNumber(peopleNumber != null && peopleNumber > 0 ? peopleNumber : 1);
            serviceOrderDto.setPeopleType(StringUtil.isNotEmpty(peopleType) ? peopleType : "1A");
            if (StringUtil.isNotEmpty(peopleRemarks))
                serviceOrderDto.setPeopleRemarks(peopleRemarks);
            if (StringUtil.isNotEmpty(serviceId))
                serviceOrderDto.setServiceId(StringUtil.toInt(serviceId));
            if ("OVST".equalsIgnoreCase(type)
                    && ((schoolId == null || schoolId <= 0) && (courseId == null || courseId <= 0)))
                return new Response<Integer>(1, "创建留学服务订单必须选择一个学校.", 0);
            if ("OVST".equalsIgnoreCase(type) && (schoolId == null || schoolId <= 0)
                    && (schoolInstitutionLocationId == null || schoolInstitutionLocationId <= 0))// 排除原来的留学
                return new Response<Integer>(1, "创建留学服务订单必须选择一个校区.", 0);
            if (schoolId != null && schoolId > 0)
                serviceOrderDto.setSchoolId(schoolId);
            serviceOrderDto.setState(ServiceOrderController.ReviewAdviserStateEnum.PENDING.toString());
            // if (ServiceOrderTypeEnum.ZX.toString().equalsIgnoreCase(type) &&
            // StringUtil.isNotEmpty(officialId)){
            // if (StringUtil.toInt(officialId) == 0)//没有文案的咨询直接订单完成
            // serviceOrderDto.setState(ReviewAdviserStateEnum.COMPLETE.toString());
            // }
            serviceOrderDto.setSettle(isSettle != null && "true".equalsIgnoreCase(isSettle));

            if (StringUtil.isNotEmpty(isCOE)) {
                serviceOrderDto.setIsCOE(isCOE);
            }
            if (StringUtil.isNotEmpty(isCOE1)) {
                serviceOrderDto.setIsCOE(isCOE1);
            }

            serviceOrderDto.setUrgentState(urgentState);
            serviceOrderDto.setDepositUser(isDepositUser != null && "true".equalsIgnoreCase(isDepositUser));
            if (StringUtil.isNotEmpty(subagencyId))
                serviceOrderDto.setSubagencyId(StringUtil.toInt(subagencyId));
            serviceOrderDto.setPay("true".equalsIgnoreCase(isPay));
            if (StringUtil.isNotEmpty(receiveTypeId))
                serviceOrderDto.setReceiveTypeId(StringUtil.toInt(receiveTypeId));
            if (StringUtil.isNotEmpty(receiveDate))
                serviceOrderDto.setReceiveDate(new Date(Long.parseLong(receiveDate)));
            if (StringUtil.isNotEmpty(receivable))
                serviceOrderDto.setReceivable(Double.parseDouble(receivable));
            if (StringUtil.isNotEmpty(discount))
                serviceOrderDto.setDiscount(Double.parseDouble(discount));
            if (StringUtil.isNotEmpty(received))
                serviceOrderDto.setReceived(Double.parseDouble(received));
            if (installment != null && installment > 0)
                serviceOrderDto.setInstallment(installment);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl1))
                serviceOrderDto.setPaymentVoucherImageUrl1(paymentVoucherImageUrl1);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl2))
                serviceOrderDto.setPaymentVoucherImageUrl2(paymentVoucherImageUrl2);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl3))
                serviceOrderDto.setPaymentVoucherImageUrl3(paymentVoucherImageUrl3);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl4))
                serviceOrderDto.setPaymentVoucherImageUrl4(paymentVoucherImageUrl4);
            if (StringUtil.isNotEmpty(paymentVoucherImageUrl4))
                serviceOrderDto.setPaymentVoucherImageUrl5(paymentVoucherImageUrl5);
            if (StringUtil.isNotEmpty(lowPriceImageUrl))
                serviceOrderDto.setLowPriceImageUrl(lowPriceImageUrl);
            if (StringUtil.isNotEmpty(perAmount))
                serviceOrderDto.setPerAmount(Double.parseDouble(perAmount));
            if (StringUtil.isNotEmpty(amount))
                serviceOrderDto.setAmount(Double.parseDouble(amount));
            if (StringUtil.isNotEmpty(expectAmount))
                serviceOrderDto.setExpectAmount(Double.parseDouble(expectAmount));
            if (StringUtil.isNotEmpty(currency))
                serviceOrderDto.setCurrency(currency);
            if (StringUtil.isNotEmpty(exchangeRate))
                serviceOrderDto.setExchangeRate(Double.parseDouble(exchangeRate));
            if (StringUtil.isNotEmpty(gst))
                serviceOrderDto.setGst(Double.parseDouble(gst));
            if (StringUtil.isNotEmpty(deductGst))
                serviceOrderDto.setDeductGst(Double.parseDouble(deductGst));
            if (StringUtil.isNotEmpty(bonus))
                serviceOrderDto.setBonus(Double.parseDouble(bonus));
            if (StringUtil.isNotEmpty(userId))
                if (userService.getUserById(StringUtil.toInt(userId)) == null) {
                    return new Response<Integer>(1, "用户编号错误(" + userId + ")，创建失败.", 0);
                } else {
                    if (userService.getUserById(StringUtil.toInt(userId)).getPhone().equalsIgnoreCase("00000000000")) {
                        return new Response<Integer>(1,
                                "用户号码不合法(" + userService.getUserById(StringUtil.toInt(userId)).getPhone() + ")，创建失败.",
                                0);
                    } else {
                        serviceOrderDto.setUserId(StringUtil.toInt(userId));
                    }
                }
            if (StringUtil.isNotEmpty(maraId) && !"SIV".equalsIgnoreCase(serviceOrderDto.getType())
                    && !"NSV".equalsIgnoreCase(serviceOrderDto.getType())
                    && !"MT".equalsIgnoreCase(serviceOrderDto.getType())) // SIV主订单和MT主订单不需要mara
                serviceOrderDto.setMaraId(StringUtil.toInt(maraId));
            if (StringUtil.isNotEmpty(adviserId))
                serviceOrderDto.setAdviserId(StringUtil.toInt(adviserId));
            serviceOrderDto.setOfficialId(StringUtil.toInt(officialId));
            if (StringUtil.isNotEmpty(remarks))
                serviceOrderDto.setRemarks(remarks);
            if (StringUtil.isNotEmpty(closedReason))
                serviceOrderDto.setClosedReason(closedReason);
            if (StringUtil.isNotEmpty(information))
                serviceOrderDto.setInformation(information);
            serviceOrderDto.setHistory(isHistory != null && "true".equalsIgnoreCase(isHistory));
            if (StringUtil.isNotEmpty(nutCloud))
                serviceOrderDto.setNutCloud(nutCloud);
            if (StringUtil.isEmpty(serviceAssessId)
                    && serviceAssessService.seleteAssessByServiceId(serviceId).size() > 0) {
                return new Response(1, "没有选择职业!");
            }
            List<ServiceOrderApplicantDTO> serviceOrderApplicantList = null;
            if (StringUtil.isNotEmpty(serviceOrderApplicantListJson)) {
                serviceOrderApplicantList = JSONObject.parseArray(serviceOrderApplicantListJson,
                        ServiceOrderApplicantDTO.class);
                if (servicePackageIds != null) {
                    if (!ListUtil.isEmpty(serviceOrderApplicantList) && serviceOrderApplicantList.size() == 1 && !servicePackageIds.contains("-")) {
                        serviceOrderDto.setApplicantId(serviceOrderApplicantList.get(0).getApplicantId());
                    }
                } else {
                    if (!ListUtil.isEmpty(serviceOrderApplicantList) && serviceOrderApplicantList.size() == 1) {
                        serviceOrderDto.setApplicantId(serviceOrderApplicantList.get(0).getApplicantId());
                    }
                }

                if (serviceOrderDto.getServiceId() == 25) {
                    serviceOrderDto.setApplicantId(serviceOrderApplicantList.get(0).getApplicantId());
                }
            } else {
                return new Response<Integer>(1, "请选择申请人.", null);
            }
            String[] serviceAssessCategorysplit = null;
            if (StringUtil.isNotEmpty(serviceAssessId) && !type.equalsIgnoreCase("SIV")) {
                if ((!type.equalsIgnoreCase("SIV") && !type.equalsIgnoreCase("NSV"))
                        && serviceAssessService.seleteAssessByServiceId(serviceId).size() == 0)
                    return new Response(1, "当前服务编号不是评估(" + serviceId + ")，创建失败.", 0);
                serviceOrderDto.setServiceAssessId(serviceAssessId);
                if (serviceAssessCategoryId != null) {
                    serviceAssessCategorysplit = serviceAssessId.split(",");
                    if (serviceAssessId.contains(",")) {
                        serviceOrderDto.setServiceAssessId("0");
                    }
                    if (serviceAssessCategorysplit.length == 1) {
                        serviceOrderDto.setServiceAssessCategoryId(StringUtil.toInt(serviceAssessCategoryId));
                    }
                    if (serviceAssessCategorysplit.length > 1) {
                        serviceOrderDto.setApplicantId(0);
                    }
                }
            }
            if (isHistory != null && "true".equalsIgnoreCase(isHistory))
                serviceOrderDto.setRealPeopleNumber(0);
            else
                serviceOrderDto.setRealPeopleNumber(peopleNumber != null && peopleNumber > 0 ? peopleNumber : 1);
            String cleanedVerifyCode = cleanVerifyCode(verifyCode);
            if (StringUtil.isNotEmpty(cleanedVerifyCode)) {
                serviceOrderDto.setVerifyCode(cleanedVerifyCode);
                serviceOrderDto.setRefNo(refNo);
            }
            if (courseId != null && courseId > 0) {
                serviceOrderDto.setCourseId(courseId);
                serviceOrderDto.setSchoolId(0);
                if (StringUtil.isNotEmpty(institutionTradingName))
                    serviceOrderDto.setInstitutionTradingName(institutionTradingName);
            }
            if (schoolInstitutionLocationId != null && schoolInstitutionLocationId > 0)
                serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId);
            if (StringUtil.isNotEmpty(servicePackageIds)) {
                String[] split = servicePackageIds.split(",");
                serviceOrderDto.setEOINumber(split.length);
            }
            if (StringUtil.isNotEmpty(servicePackageIdsEOI)) {
                String[] split = servicePackageIdsEOI.split(",");
                serviceOrderDto.setEOINumber(split.length);
            }
            if (bindingOrderId != null && bindingOrderId > 0) {
                serviceOrderDto.setBindingOrder(bindingOrderId);
            }
            if (expectTimeEnrollment != null) {
                serviceOrderDto.setExpectTimeEnrollment(expectTimeEnrollment);
            }
            if (isApplyVisa != null) {
                serviceOrderDto.setIsApplyVisa(isApplyVisa);
            }
            if (StringUtil.isNotEmpty(visaNumber)) {
                serviceOrderDto.setVisaNumber(visaNumber);
            }
            // 评估订单需要评估分数
            if (StringUtil.isNotEmpty(scoreOptions)) {
                serviceOrderDto.setScoreOptions(scoreOptions);
            }
            if (StringUtil.isNotEmpty(zeroScoreOptions)) {
                serviceOrderDto.setZeroScoreOptions(zeroScoreOptions);
            }
            if (StringUtil.isNotEmpty(scoreState)) {
                serviceOrderDto.setScoreState(scoreState);
            }
            if (StringUtil.isNotEmpty(scoreMark)) {
                serviceOrderDto.setScoreMark(scoreMark);
            }
            if (StringUtil.isNotEmpty(applicantId)) {
                serviceOrderDto.setApplicantId(Integer.parseInt(applicantId));
            }
            if (StringUtil.isNotEmpty(contractData)) {
                serviceOrderDto.setContractData(contractData);
            }
            if (StringUtil.isNotEmpty(eoiType)) {
                serviceOrderDto.setEoiType(eoiType);
            }
            if (serviceOrderJsonRequest.getInstallment() == 1) {
                double received1 = serviceOrderDto.getReceived();
                serviceOrderDto.setReceivable(received1);
                serviceOrderDto.setAmount(received1);
                if ("CNY".equalsIgnoreCase(currency)) {
                    serviceOrderDto.setGst(received1 / serviceOrderDto.getExchangeRate() / 11);
                    serviceOrderDto.setDeductGst(received1 / serviceOrderDto.getExchangeRate() - serviceOrderDto.getGst());
                    serviceOrderDto.setExpectAmount(received1 / serviceOrderDto.getExchangeRate());
                } else {
                    serviceOrderDto.setGst(received1 / 11);
                    serviceOrderDto.setDeductGst(received1  / 1.1);
                    serviceOrderDto.setExpectAmount(received1);
                }
                serviceOrderDto.setPerAmount(received1);
                serviceOrderDto.setInstallment(serviceOrderJsonRequest.getInstallment());
            }
            if (serviceOrderJsonRequest.getInstallment() > 1) {
                double received1 = serviceOrderDto.getAmount();
                serviceOrderDto.setReceivable(Double.parseDouble(received));
                serviceOrderDto.setAmount(received1);
                serviceOrderDto.setReceived(received1);
                if ("CNY".equalsIgnoreCase(currency)) {
                    serviceOrderDto.setGst(received1 / serviceOrderDto.getExchangeRate() / 11);
                    serviceOrderDto.setDeductGst(received1 / serviceOrderDto.getExchangeRate() - serviceOrderDto.getGst());
                    serviceOrderDto.setExpectAmount(received1 / serviceOrderDto.getExchangeRate());
                } else {
                    serviceOrderDto.setGst(received1 / 11);
                    serviceOrderDto.setDeductGst(received1  / 1.1);
                    serviceOrderDto.setExpectAmount(received1);
                }
                serviceOrderDto.setPerAmount(received1);
                serviceOrderDto.setInstallment(serviceOrderJsonRequest.getInstallment());
            }

            boolean traServiceOrder = isTraServiceOrderRequest(serviceOrderJsonRequest);
            if (traServiceOrder) {
                // TRA主订单也保存第一个阶段子订单对应的职业，不能再固定保存为0。
                String firstServiceAssessId = getFirstTraServiceAssessId(serviceAssessId,
                        serviceAssessCategorysplit);
                if (StringUtil.isNotEmpty(firstServiceAssessId))
                    serviceOrderDto.setServiceAssessId(firstServiceAssessId);
                // 多职业TRA在前面的分支只给子订单设置职评分类，主订单也需要保存分类，
                // 否则ServiceOrderServiceImpl不会写入b_assess_category。
                if (StringUtil.isNotEmpty(serviceAssessCategoryId))
                    serviceOrderDto.setServiceAssessCategoryId(StringUtil.toInt(serviceAssessCategoryId));
            }

            int addResult = serviceOrderService.addServiceOrder(serviceOrderDto);
            if (addResult > 0) {
                ServiceOrderAndManage serviceOrderAndManage = new ServiceOrderAndManage();
                serviceOrderAndManage.setServiceOrderManageId(manageId);
                serviceOrderAndManage.setServiceOrderId(addResult);
                serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                if (isUpdate) {
                    ServiceOrderAndManage serviceOrderAndManageById = serviceOrderManageService.getServiceOrderAndManageById(serviceOrderDto.getId());
                    if (serviceOrderAndManageById == null) {
                        return new Response<Integer>(1, "创建失败.", 0);
                    }
                    ServiceOrderDTO serviceOrderManageDAOServiceOrderById = serviceOrderManageService.getServiceOrderById(serviceOrderAndManageById.getServiceOrderManageId());
                    ServiceOrderDTO serviceOrderById = serviceOrderService.getServiceOrderById(serviceOrderDto.getId());
                    if (serviceOrderById.getApplicantParentId() == 0) {
                        serviceOrderManageDAOServiceOrderById.setReceivable(serviceOrderManageDAOServiceOrderById.getReceivable() + serviceOrderById.getReceivable());
                        serviceOrderManageDAOServiceOrderById.setReceived(serviceOrderManageDAOServiceOrderById.getReceived() + serviceOrderById.getReceived());
                        serviceOrderManageDAOServiceOrderById.setAmount(serviceOrderManageDAOServiceOrderById.getAmount() + serviceOrderById.getAmount());
                        serviceOrderManageDAOServiceOrderById.setGst(serviceOrderManageDAOServiceOrderById.getGst() + serviceOrderById.getGst());
                        serviceOrderManageDAOServiceOrderById.setDeductGst(serviceOrderManageDAOServiceOrderById.getDeductGst() + serviceOrderById.getDeductGst());
                        serviceOrderManageDAOServiceOrderById.setBonus(serviceOrderManageDAOServiceOrderById.getBonus() + serviceOrderById.getBonus());
                        serviceOrderManageDAOServiceOrderById.setExpectAmount(serviceOrderManageDAOServiceOrderById.getExpectAmount() + serviceOrderById.getExpectAmount());
                        serviceOrderManageDAOServiceOrderById.setPerAmount(serviceOrderManageDAOServiceOrderById.getPerAmount() + serviceOrderById.getPerAmount());
                        serviceOrderService.updateServiceOrder(serviceOrderManageDAOServiceOrderById);
                    }
                }
                int serviceOrderId = serviceOrderDto.getId();
                String msg = "";
                if (adminUserLoginInfo != null)
                    serviceOrderService.approval(serviceOrderDto.getId(), adminUserLoginInfo.getId(),
                            serviceOrderDto.getState(), null, null, null);
                clearVerifyCodeAndRefNo(serviceOrderDto);
                // 虽然设计了可以逗号分割保存多个申请人ID，但后来讨论需求后要求如果有多个申请人则创建多条子订单
                if (!ListUtil.isEmpty(serviceOrderApplicantList) && serviceOrderApplicantList.size() >= 1) {
                    for (ServiceOrderApplicantDTO serviceOrderApplicantDto : serviceOrderApplicantList) {
//					ServiceOrderApplicantDTO serviceOrderApplicantDto = serviceOrderApplicantList.get(0);
                        serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                        if (serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDto) <= 0) {
                            List<Integer> ids = new ArrayList<>();
                            ids.add(serviceOrderDto.getId());
                            serviceOrderService.deleteServiceOrderById(ids);
                            return new Response<Integer>(1, "申请人关联失败.", null);
                        }
                    }
                } else {
                    List<Integer> ids = new ArrayList<>();
                    ids.add(serviceOrderDto.getId());
                    serviceOrderService.deleteServiceOrderById(ids);
                    return new Response<Integer>(1, "申请人参数错误.", null);
                }
                for (ServiceOrderApplicantDTO serviceOrderApplicantDto : serviceOrderApplicantList) {
                    if (serviceOrderApplicantDto.getApplicantId() <= 0)
                        continue;
                    serviceOrderDto.setApplicantId(serviceOrderApplicantDto.getApplicantId());
                    serviceOrderDto.setApplicantParentId(serviceOrderId);
                    // 创建子服务订单
                    if (StringUtil.isNotEmpty(servicePackageIds)) {
                        List<String> servicePackageIdList = new ArrayList<>(Arrays.asList(servicePackageIds.split(",")));
                        List<String> servicePackageIdsEOIList = new ArrayList<>();
                        if (StringUtil.isNotEmpty(servicePackageIdsEOI)) {
                            servicePackageIdsEOIList = new ArrayList<>(Arrays.asList(servicePackageIdsEOI.split(",")));
                            for (String s : servicePackageIdList) {
                                int i = Integer.parseInt(s);
                                try {
                                    ServicePackageDTO byId = servicePackageService.getById(i);
                                    if (!"EOI".equals(byId.getType())) {
                                        servicePackageIdsEOIList.add(s);
                                    }
                                } catch (ServiceException ex) {
                                    throw new RuntimeException(ex);
                                }
                            }
                        } else {
                            servicePackageIdsEOIList.addAll(servicePackageIdList);
                        }
                        serviceOrderDto.setParentId(serviceOrderId);
                        int EOICount = 0;
                        for (String servicePackageId : servicePackageIdsEOIList) {
                            int id = 0;
                            String[] split = null;
                            if (!"SIV".equalsIgnoreCase(type) && !"NSV".equalsIgnoreCase(type)) {
                                if (servicePackageId.contains("-")) {
                                    split = servicePackageId.split("-");
                                }
                                if (split != null && split.length > 1) {
                                    id = StringUtil.toInt(split[0]);
                                }
                            } else {
                                id = StringUtil.toInt(servicePackageId);
                            }
                            ServicePackageDTO servicePackageDTO = servicePackageService.getById(id);
                            if (servicePackageDTO == null) {
                                msg += "服务包不存在(" + id + "),请检查参数. ";
                                continue;
                            }
                            serviceOrderDto.setEOINumber(null);
                            if ("EOI".equals(servicePackageDTO.getType())) {
                                EOICount++;
                                serviceOrderDto.setEOINumber(EOICount);
                                if (StringUtil.isNotEmpty(eoiType)) {
                                    serviceOrderDto.setEoiType(eoiType);
                                }
                            }  else {
                                serviceOrderDto.setEoiType(null);
                            }
                            if ("true".equals(isPay)) {
                                serviceOrderDto.setPay(true);
                            }
                            serviceOrderDto.setServicePackageId(id);
                            ServicePackageDTO servicePackageDto = servicePackageService.getById(id);
                            if (servicePackageDto == null)
                                return new Response<Integer>(1, "服务包不存在.", null);
                            serviceOrderDto.setServiceAssessId(
                                    "CA".equalsIgnoreCase(servicePackageDto.getType()) ? serviceAssessId : null);
                            if (split != null && split.length > 1) {
                                serviceOrderDto.setServiceAssessId(split[1]);
                            }
                            if (StringUtil.isNotEmpty(serviceAssessId) && "SIV".equalsIgnoreCase(type)) {
                                serviceOrderDto.setServiceAssessId(serviceAssessId);
                            }
                            serviceOrderDto.setType("VISA"); // 独立技术移民子订单为VISA
//                            serviceOrderDto.setPay(false); // 独立技术移民子订单都未支付
                            serviceOrderDto.setVerifyCode(null); // 独立技术移民子订单都没有对账Code
                            if (StringUtil.isNotEmpty(maraId))
                                serviceOrderDto.setMaraId(StringUtil.toInt(maraId)); // 独立技术移民子订单需要mara
                            if (StringUtil.isNotEmpty(officialId))
                                serviceOrderDto.setOfficialId(StringUtil.toInt(officialId)); // 独立技术移民子订单需要文案
                            msg += addApplicantChildServiceOrders(serviceOrderDto, serviceOrderApplicantDto,
                                    serviceOrderAndManage, adminUserLoginInfo, traServiceOrder, serviceOrderId);
                        }
                        if (serviceOrderApplicantList.size() == 1)
                            break;
                    } else if (serviceAssessCategorysplit != null && serviceAssessCategorysplit.length > 1) {
                        for (String s : serviceAssessCategorysplit) {
                            serviceOrderDto.setId(0);
                            serviceOrderDto.setVerifyCode(null);
                            if (serviceAssessCategoryId == null) {
                                serviceOrderDto.setParentId(serviceOrderDto.getId());
                            }
                            serviceOrderDto.setServiceAssessCategoryId(StringUtil.toInt(serviceAssessCategoryId));
                            serviceOrderDto.setServiceAssessId(s);
                            msg += addApplicantChildServiceOrders(serviceOrderDto, serviceOrderApplicantDto,
                                    serviceOrderAndManage, adminUserLoginInfo, traServiceOrder, serviceOrderId);
                        }
                    } else if (traServiceOrder && serviceAssessCategorysplit != null
                            && serviceAssessCategorysplit.length == 1) {
                        // 单申请人、单职业的TRA也保留一条PENDING主订单，四个阶段作为REVIEW子订单。
                        serviceOrderDto.setId(0);
                        serviceOrderDto.setParentId(0);
                        serviceOrderDto.setServiceAssessCategoryId(StringUtil.toInt(serviceAssessCategoryId));
                        serviceOrderDto.setServiceAssessId(serviceAssessCategorysplit[0]);
                        msg += addApplicantChildServiceOrders(serviceOrderDto, serviceOrderApplicantDto,
                                serviceOrderAndManage, adminUserLoginInfo, true, serviceOrderId);
                        serviceOrderDto.setId(serviceOrderId);
                        serviceOrderDto.setApplicantParentId(0);
                        serviceOrderDto.setCompletionPhase(null);
                        serviceOrderDto.setState(ServiceOrderController.ReviewAdviserStateEnum.PENDING.toString());
                    } else if (serviceOrderApplicantList.size() > 1) {
                        serviceOrderDto.setId(0);
                        serviceOrderDto.setVerifyCode(null);
                        msg += addApplicantChildServiceOrders(serviceOrderDto, serviceOrderApplicantDto,
                                serviceOrderAndManage, adminUserLoginInfo, traServiceOrder, serviceOrderId);
                    }
                }
                if ("OVST".equalsIgnoreCase(type) && (schoolId2 != null && schoolId2 > 0) || (courseId2 != null
                        && courseId2 > 0 && schoolInstitutionLocationId2 != null && schoolInstitutionLocationId2 > 0)) {
                    serviceOrderDto.setId(0);
                    if (StringUtil.isNotEmpty(isCOE2)) {
                        serviceOrderDto.setIsCOE(isCOE2);
                    } else {
                        serviceOrderDto.setIsCOE(null);
                    }
                    if (schoolId2 != null && schoolId2 > 0) {
                        serviceOrderDto.setSchoolId(schoolId2);
                        serviceOrderDto.setCourseId(0);
                        serviceOrderDto.setSchoolInstitutionLocationId(0);
                    }
                    if (courseId2 != null && courseId2 > 0 && schoolInstitutionLocationId2 != null
                            && schoolInstitutionLocationId2 > 0) {
                        serviceOrderDto.setCourseId(courseId2);
                        serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId2);
                        serviceOrderDto.setSchoolId(0);
                        if (StringUtil.isNotEmpty(institutionTradingName2))
                            serviceOrderDto.setInstitutionTradingName(institutionTradingName2);
                    }
                    int i = serviceOrderService.addServiceOrder(serviceOrderDto);
                    if (i > 0 && adminUserLoginInfo != null) {
                        serviceOrderAndManage.setServiceOrderId(i);
                        int t = serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                        serviceOrderService.approval(serviceOrderDto.getId(), adminUserLoginInfo.getId(),
                                serviceOrderDto.getState(), null, null, null);
                        if (serviceOrderApplicantList.size() > 0) {
                            ServiceOrderApplicantDTO serviceOrderApplicantDto = serviceOrderApplicantList.get(0);
                            serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                            if (serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDto) == 0)
                                msg += "申请人子服务订单2创建失败(" + serviceOrderApplicantDto + "). ";
                        }
                        msg += "创建第二学校服务订单成功(第二服务订单编号:" + serviceOrderDto.getId() + "). ";
                    } else
                        msg += "创建第二学校服务订单失败(第二学校编号:" + schoolId2 + "). ";
                }
                if ("OVST".equalsIgnoreCase(type) && (schoolId3 != null && schoolId3 > 0) || (courseId3 != null
                        && courseId3 > 0 && schoolInstitutionLocationId3 != null && schoolInstitutionLocationId3 > 0)) {
                    serviceOrderDto.setId(0);
                    if (StringUtil.isNotEmpty(isCOE3)) {
                        serviceOrderDto.setIsCOE(isCOE3);
                    } else {
                        serviceOrderDto.setIsCOE(null);
                    }
                    if (schoolId3 != null && schoolId3 > 0) {
                        serviceOrderDto.setSchoolId(schoolId3);
                        serviceOrderDto.setCourseId(0);
                        serviceOrderDto.setSchoolInstitutionLocationId(0);
                    }
                    if (courseId3 != null && courseId3 > 0 && schoolInstitutionLocationId3 != null
                            && schoolInstitutionLocationId3 > 0) {
                        serviceOrderDto.setCourseId(courseId3);
                        serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId3);
                        serviceOrderDto.setSchoolId(0);
                        if (StringUtil.isNotEmpty(institutionTradingName3))
                            serviceOrderDto.setInstitutionTradingName(institutionTradingName3);
                    }
                    int i = serviceOrderService.addServiceOrder(serviceOrderDto);
                    if (i > 0 && adminUserLoginInfo != null) {
                        serviceOrderAndManage.setServiceOrderId(i);
                        int t = serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                        serviceOrderService.approval(serviceOrderDto.getId(), adminUserLoginInfo.getId(),
                                serviceOrderDto.getState(), null, null, null);
                        if (serviceOrderApplicantList.size() > 0) {
                            ServiceOrderApplicantDTO serviceOrderApplicantDto = serviceOrderApplicantList.get(0);
                            serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                            if (serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDto) == 0)
                                msg += "申请人子服务订单3创建失败(" + serviceOrderApplicantDto + "). ";
                        }
                        msg += "创建第三学校服务订单成功(第三服务订单编号:" + serviceOrderDto.getId() + "). ";
                    } else
                        msg += "创建第三学校服务订单失败(第三学校编号:" + schoolId3 + "). ";
                }
                if ("OVST".equalsIgnoreCase(type) && (schoolId4 != null && schoolId4 > 0) || (courseId4 != null
                        && courseId4 > 0 && schoolInstitutionLocationId4 != null && schoolInstitutionLocationId4 > 0)) {
                    serviceOrderDto.setId(0);
                    if (StringUtil.isNotEmpty(isCOE4)) {
                        serviceOrderDto.setIsCOE(isCOE4);
                    } else {
                        serviceOrderDto.setIsCOE(null);
                    }
                    if (schoolId4 != null && schoolId4 > 0) {
                        serviceOrderDto.setSchoolId(schoolId4);
                        serviceOrderDto.setCourseId(0);
                        serviceOrderDto.setSchoolInstitutionLocationId(0);
                    }
                    if (courseId4 != null && courseId4 > 0 && schoolInstitutionLocationId4 != null
                            && schoolInstitutionLocationId4 > 0) {
                        serviceOrderDto.setCourseId(courseId4);
                        serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId4);
                        serviceOrderDto.setSchoolId(0);
                        if (StringUtil.isNotEmpty(institutionTradingName4))
                            serviceOrderDto.setInstitutionTradingName(institutionTradingName4);
                    }
                    int i = serviceOrderService.addServiceOrder(serviceOrderDto);
                    if (i > 0 && adminUserLoginInfo != null) {
                        serviceOrderAndManage.setServiceOrderId(i);
                        int t = serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                        serviceOrderService.approval(serviceOrderDto.getId(), adminUserLoginInfo.getId(),
                                serviceOrderDto.getState(), null, null, null);
                        if (serviceOrderApplicantList.size() > 0) {
                            ServiceOrderApplicantDTO serviceOrderApplicantDto = serviceOrderApplicantList.get(0);
                            serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                            if (serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDto) == 0)
                                msg += "申请人子服务订单4创建失败(" + serviceOrderApplicantDto + "). ";
                        }
                        msg += "创建第四学校服务订单成功(第四服务订单编号:" + serviceOrderDto.getId() + "). ";
                    } else
                        msg += "创建第四学校服务订单失败(第四学校编号:" + schoolId4 + "). ";
                }
                if ("OVST".equalsIgnoreCase(type) && (schoolId5 != null && schoolId5 > 0) || (courseId5 != null
                        && courseId5 > 0 && schoolInstitutionLocationId5 != null && schoolInstitutionLocationId5 > 0)) {
                    serviceOrderDto.setId(0);
                    if (StringUtil.isNotEmpty(isCOE5)) {
                        serviceOrderDto.setIsCOE(isCOE5);
                    } else {
                        serviceOrderDto.setIsCOE(null);
                    }
                    if (schoolId5 != null && schoolId5 > 0) {
                        serviceOrderDto.setSchoolId(schoolId5);
                        serviceOrderDto.setCourseId(0);
                        serviceOrderDto.setSchoolInstitutionLocationId(0);
                    }
                    if (courseId5 != null && courseId5 > 0 && schoolInstitutionLocationId5 != null
                            && schoolInstitutionLocationId5 > 0) {
                        serviceOrderDto.setCourseId(courseId5);
                        serviceOrderDto.setSchoolInstitutionLocationId(schoolInstitutionLocationId5);
                        serviceOrderDto.setSchoolId(0);
                        if (StringUtil.isNotEmpty(institutionTradingName5))
                            serviceOrderDto.setInstitutionTradingName(institutionTradingName5);
                    }
                    int i = serviceOrderService.addServiceOrder(serviceOrderDto);
                    if (i > 0 && adminUserLoginInfo != null) {
                        serviceOrderAndManage.setServiceOrderId(i);
                        int t = serviceOrderManageService.addServiceOrderAndManage(serviceOrderAndManage);
                        serviceOrderService.approval(serviceOrderDto.getId(), adminUserLoginInfo.getId(),
                                serviceOrderDto.getState(), null, null, null);
                        if (serviceOrderApplicantList.size() > 0) {
                            ServiceOrderApplicantDTO serviceOrderApplicantDto = serviceOrderApplicantList.get(0);
                            serviceOrderApplicantDto.setServiceOrderId(serviceOrderDto.getId());
                            if (serviceOrderApplicantService.addServiceOrderApplicant(serviceOrderApplicantDto) == 0)
                                msg += "申请人子服务订单5创建失败(" + serviceOrderApplicantDto + "). ";
                        }
                        msg += "创建第五学校服务订单成功(第五服务订单编号:" + serviceOrderDto.getId() + "). ";
                    } else
                        msg += "创建第五学校服务订单失败(第五学校编号:" + schoolId5 + "). ";
                }
                return new Response<Integer>(0, msg, serviceOrderDto.getId());
            } else if (addResult == -1) {
                return new Response<Integer>(1, "当前订单可分配额度不足，请选择其他订单绑定", 0);
            } else if (addResult == -2) {
                return new Response<Integer>(1, "绑定失败，EOI订单只可绑定独立技术移民订单，请核实", 0);
            } else {
                return new Response<Integer>(1, "创建失败.", 0);
            }
        } catch (ServiceException e) {
            return new Response<Integer>(e.getCode(), e.getMessage(), 0);
        }
    }

    /**
     * 每个职业/申请人的TRA生成四个阶段子订单，主订单保持PENDING，阶段子订单保存为REVIEW。
     */
    private String addApplicantChildServiceOrders(ServiceOrderDTO order, ServiceOrderApplicantDTO applicant,
                                                  ServiceOrderAndManage relation, AdminUserLoginInfo operator,
                                                  boolean traServiceOrder, int parentOrderId) throws ServiceException {
        String[] phases = traServiceOrder
                ? new String[]{"PSA", "JRE", "JRWA", "JRFA"} : new String[]{null};
        String message = "";
        for (String phase : phases) {
            order.setId(0);
            if (traServiceOrder)
                order.setParentId(parentOrderId);
            order.setCompletionPhase(phase);
            if (traServiceOrder)
                order.setState(ServiceOrderController.ReviewAdviserStateEnum.PENDING.toString());
            int childId = serviceOrderService.addServiceOrder(order);
            if (childId <= 0) {
                if (traServiceOrder)
                    throw new IllegalStateException("TRA阶段子订单创建失败：" + phase);
                message += "子服务订单创建失败(" + order + "). ";
                continue;
            }
            if (traServiceOrder && !isTraServiceOrder(childId))
                throw new IllegalStateException("TRA子订单类别校验失败：" + phase);
            relation.setServiceOrderId(childId);
            int relationResult = serviceOrderManageService.addServiceOrderAndManage(relation);
            if (traServiceOrder && relationResult <= 0)
                throw new IllegalStateException("TRA阶段子订单管理关联失败：" + phase);
            serviceOrderService.approval(childId, operator.getId(), order.getState(), null, null, null);
            applicant.setServiceOrderId(childId);
            if (serviceOrderApplicantService.addServiceOrderApplicant(applicant) <= 0) {
                if (traServiceOrder)
                    throw new IllegalStateException("TRA阶段子订单申请人关联失败：" + phase);
                message += "申请人子服务订单创建失败(" + applicant + "). ";
            }
            clearVerifyCodeAndRefNo(order);
        }
        return message;
    }

    private boolean isTraServiceOrderRequest(ServiceOrderJsonRequest request) {
        return request != null
                && StringUtil.isNotEmpty(request.getServiceId())
                && StringUtil.isNotEmpty(request.getServiceAssessCategoryId())
                && StringUtil.toInt(request.getServiceId()) == 24
                && StringUtil.toInt(request.getServiceAssessCategoryId()) == 9;
    }

    private String getFirstTraServiceAssessId(String serviceAssessId, String[] serviceAssessCategorysplit) {
        String firstServiceAssessId = null;
        if (serviceAssessCategorysplit != null && serviceAssessCategorysplit.length > 0) {
            firstServiceAssessId = serviceAssessCategorysplit[0];
        } else if (StringUtil.isNotEmpty(serviceAssessId)) {
            firstServiceAssessId = serviceAssessId.split(",")[0];
        }
        if (StringUtil.isNotEmpty(firstServiceAssessId) && firstServiceAssessId.contains("-")) {
            String[] serviceAssessParts = firstServiceAssessId.split("-");
            if (serviceAssessParts.length > 1 && StringUtil.isNotEmpty(serviceAssessParts[1]))
                firstServiceAssessId = serviceAssessParts[1];
        }
        return firstServiceAssessId;
    }

    private boolean isTraServiceOrder(Integer serviceOrderId) {
        if (serviceOrderId == null || serviceOrderId <= 0) {
            return false;
        }
        ServiceOrderDO order = serviceOrderDAO.getServiceOrderById(serviceOrderId);
        ServiceCategory category = serviceAssessDao.getCategoryIdByServiceOrderId(serviceOrderId);
        return order != null && Integer.valueOf(24).equals(order.getServiceId())
                && category != null && Integer.valueOf(9).equals(category.getId());
    }

}
