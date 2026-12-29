package org.zhinanzhen.b.controller;

import com.ikasoa.core.utils.StringUtil;
import org.dozer.DozerBeanMapper;
import org.dozer.Mapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.util.ResourceUtils;
import org.springframework.web.bind.annotation.*;
import org.zhinanzhen.b.controller.BaseCommissionOrderController.CommissionStateEnum;
import org.zhinanzhen.b.controller.BaseCommissionOrderController.ReviewKjStateEnum;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.CommissionOrderService;
import org.zhinanzhen.b.service.InvoiceService;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.pojo.*;
import org.zhinanzhen.tb.controller.BaseController;
import org.zhinanzhen.tb.controller.ListResponse;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.service.ServiceException;
import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.FileNotFoundException;
import java.text.SimpleDateFormat;
import java.util.*;


/**
 * Created with IntelliJ IDEA.
 * User: bsz
 * Date: 2020/10/14 10:04
 * Description:
 * Version: V1.0
 */
@Controller
@CrossOrigin(origins = "*", maxAge = 3600)
@RequestMapping("/invoice")
public class InvoiceController  extends BaseController {
	
	private static final Logger LOG = LoggerFactory.getLogger(InvoiceController.class);

    private Mapper mapper = new DozerBeanMapper();

    @Resource
    private InvoiceService invoiceService;

    @Resource
    CommissionOrderService commissionOrderService;

    @Resource
    ServiceOrderService serviceOrderService;

    private SimpleDateFormat sdfNo = new SimpleDateFormat("yyyyMM");

    private SimpleDateFormat sdfDate = new SimpleDateFormat("dd/MM/yyyy");

    //查询invoice
    @RequestMapping(value = "/selectInvoice", method = RequestMethod.GET)
    @ResponseBody
    public ListResponse selectAllInvoice(
            @RequestParam(value = "invoiceNo", required = false) String invoiceNo,
            @RequestParam(value = "orderId", required = false) String orderId,
            @RequestParam(value = "createStart", required = false) String createStart,
            @RequestParam(value = "createEnd", required = false) String createEnd,
            @RequestParam(value = "kind", required = false) String kind,
            @RequestParam(value = "branch", required = false) String branch,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "pageNum") int pageNum, @RequestParam(value = "pageSize") int pageSize,
            HttpServletRequest request, HttpServletResponse response
    ) {
        if (state == null) {
            state = "";
        }
        if (pageNum < 0)
            pageNum = 0;
        if (pageSize <= 0)
            pageNum = 10;
        state = state.toUpperCase();
        List<InvoiceDTO> invoiceDTOList = invoiceService.selectInvoice(invoiceNo, orderId, createStart, createEnd, kind, branch, pageNum, pageSize, state);
        int count = invoiceService.selectCount(invoiceNo, orderId, createStart, createEnd, kind, branch, state);
        return new ListResponse(true,pageSize, count,invoiceDTOList,"ok");
    }

    @RequestMapping(value = "/count", method = RequestMethod.GET)
    @ResponseBody
    public Response count(
            @RequestParam(value = "invoiceNo", required = false) String invoiceNo,
            @RequestParam(value = "orderId", required = false) String orderId,
            @RequestParam(value = "createStart", required = false) String createStart,
            @RequestParam(value = "createEnd", required = false) String createEnd,
            @RequestParam(value = "kind", required = false) String kind,
            @RequestParam(value = "branch", required = false) String branch,
            @RequestParam(value = "state", required = false) String state
    ) {
        if (state == null) {
            state = "";
        }
        state = state.toUpperCase();
        int count = invoiceService.selectCount(invoiceNo, orderId, createStart, createEnd, kind, branch, state);
        return new Response(0, count);
    }

    @RequestMapping(value = "/updateState", method = RequestMethod.POST)
    @ResponseBody
    public Response updateState(@RequestParam(value = "invoiceNo") String invoiceNo,
                                @RequestParam(value = "invoiceIds") String invoiceIds) {

        int result = invoiceService.updateState(invoiceNo, invoiceIds);
        String fileName = null;
//        try {
//            fileName = ResourceUtils.getURL("classpath:").getPath();
            invoiceService.pdfPrint(invoiceNo, invoiceIds, fileName, true);
//        } catch (FileNotFoundException e) {
//            e.printStackTrace();
//            return new Response(1, "error");
//        }
        if (result > 0) {
            return new Response(0, "success");
        }

        return new Response(1, "fail");
    }

    //查询一个invoice
    @RequestMapping(value = "/selectInvoiecByNo", method = RequestMethod.GET)
    @ResponseBody
    public Response selectInvoiecByNo( //invoice拼错了!
            @RequestParam(value = "invoiceNo", required = true) String invoiceNo,
            @RequestParam(value = "invoiceIds", required = true) String invoiceIds,
            @RequestParam(value = "marketing", required = false) String marketing,
            HttpServletRequest req, HttpServletResponse res
    ) {
        super.setPostHeader(res);
        Response response = invoiceService.selectInvoiceByNo(invoiceNo, invoiceIds);

        return response;
    }

    //添加ServiceFee 中的查询 companyTile
    @RequestMapping(value = "/selectCompanySF", method = RequestMethod.GET)
    @ResponseBody
    public Response selectCompanySF() {
        List<InvoiceCompanyDO> companyDOS = invoiceService.selectCompany("SF");
        List<String> companyNameList = new ArrayList<>();
        if (companyDOS != null) {
            companyDOS.forEach(company -> {
                companyNameList.add(company.getName());
            });
        }

        return new Response(0, companyNameList);
    }

    //添加ServiceFee 中的查询 branch
    @RequestMapping(value = "/selectAddress", method = RequestMethod.GET)
    @ResponseBody
    public Response selectAddress() {
        List<InvoiceAddressDO> addressDOS = invoiceService.selectAddress();
        List<String> addressNameList = new ArrayList<>();
        if (addressDOS != null) {
            addressDOS.forEach(company -> {
                addressNameList.add(company.getBranch());
            });
        }

        return new Response(0, addressNameList);
    }

    //添加ServiceFeeInvoice
    @RequestMapping(value = "/addServicefee", method = RequestMethod.GET)
    @ResponseBody
    public Response addServiceFeeInvoice(
            @RequestParam(value = "branch", required = true) String branch,
            @RequestParam(value = "company", required = true) String company
    ) {
        String simpleBranch = "";
        InvoiceCompanyDTO invoiceCompanyDTO = invoiceService.addServiceFeeInvoice(branch, company);

//        HttpSession session = request.getSession();
//        List<BranchDO> branchDOS = (List<BranchDO>) session.getAttribute("branchDOS" + VERSION);
        List<InvoiceBranchDO> branchDOS = invoiceService.selectBranch();
        if (branchDOS != null) {
            for (InvoiceBranchDO branchDO : branchDOS) {
                if (branchDO.getBranch().equals(branch)) {
                    simpleBranch = branchDO.getSimple();
                }
            }
        }
        if (simpleBranch.equals(""))
            return new Response(1, "branch error!");
        if (invoiceCompanyDTO == null)
            return new Response(1, "company error!");
        String number = invoiceService.selectInvoiceBySimple(simpleBranch, "SF");
        Integer newNumber = 0;
        if (number != null) {
            newNumber = Integer.valueOf(number) + 1;
        }
        String invoiceNo = "V" + sdfNo.format(Calendar.getInstance().getTime()) + newNumber + simpleBranch;
        String invoiceDate = sdfDate.format(Calendar.getInstance().getTime());
        invoiceCompanyDTO.setInvoiceNo(invoiceNo);
        invoiceCompanyDTO.setInvoiceDate(invoiceDate);
        if (invoiceCompanyDTO != null) {
            return new Response(0, invoiceCompanyDTO);
        }

        return new Response(0, "没有数据！");
    }



    //保存serviceFee invoice
    @RequestMapping(value = "/saveServiceFeeInvoice", method = RequestMethod.POST)
    @ResponseBody
    public Response saveServiceFeeInvoice(@RequestBody Map paramMap) {
        try {
            String invoiceDate = (String) paramMap.get("invoiceDate");
            String email = (String) paramMap.get("email");
            String company = (String) paramMap.get("company");
            String abn = (String) paramMap.get("abn");
            String address = (String) paramMap.get("address");
            String tel = (String) paramMap.get("tel");
            String invoiceNo = (String) paramMap.get("invoiceNo");
            String billTo = (String) paramMap.get("billTo");
            String note = (String) paramMap.get("note");
            String accountname = (String) paramMap.get("accountname");
            String bsb = (String) paramMap.get("bsb");
            String accountno = (String) paramMap.get("accountno");
            String branch = (String) paramMap.get("branch");
            String[] idList = ((String) paramMap.get("idList")).split(",");
            List<InvoiceServiceFeeDescriptionDO> invoiceServiceFeeDescriptionDOList = (List<InvoiceServiceFeeDescriptionDO>) paramMap.get("descriptionList");

            if (invoiceService.selectInvoiceNo(invoiceNo, "b_invoice_servicefee"))
                return new Response(1, "invoiceNo repeat!");
            if (idList != null & !idList.equals("")) {
                int resultrela = invoiceService.relationVisaOrder(idList, invoiceNo, invoiceDate);
                if (resultrela > 0) {
                    return new Response(1, resultrela + "订单已经关联！");
                } else {
                    int result = invoiceService.saveServiceFeeInvoice(invoiceDate, email, company, abn, address, tel, invoiceNo,billTo, note, accountname, bsb, accountno, branch, invoiceServiceFeeDescriptionDOList);
                    resultrela = invoiceService.relationVisaOrder(idList, invoiceNo,invoiceDate);
                    if (result > 0) {
                        return new Response(0, "success");
                    }
                }
            }
            return new Response(1, "fail");
        } catch (DataAccessException ex) {
            System.out.println(ex);
            return new Response(1, "参数错误");
        } catch (Exception ex) {
            System.out.println(ex);
            return new Response(1, "系统错误，请联系管理员！");
        }

    }


    //添加School 中的查询 companyTile
    @RequestMapping(value = "/selectCompanySC", method = RequestMethod.GET)
    @ResponseBody
    public Response selectCompanySC() {
        List<InvoiceCompanyDO> companyDOS = invoiceService.selectCompany("SC");
        List<InvoiceCompanyIdNameDTO> invoiceCompanyIdNameDTOList = new ArrayList<>();
        companyDOS.forEach(company -> {
            invoiceCompanyIdNameDTOList.add(mapper.map(company, InvoiceCompanyIdNameDTO.class));
        });

        return new Response(0, invoiceCompanyIdNameDTOList);
    }

    /**
     * 查询billto公司list
     *
     * @return
     */
    @RequestMapping(value = "/selectBillTo", method = RequestMethod.GET)
    @ResponseBody
    public Response billToList(@RequestParam(value = "name",required = false)String name) {
        return new Response(0, invoiceService.billToList(name));
    }

    /**
     * 添加billto公司返回id
     *
     * @param company
     * @param abn
     * @param address
     * @return
     */
    @RequestMapping(value = "/addBillTo", method = RequestMethod.POST)
    @ResponseBody
    public Response addBillTo(@RequestParam(value = "company", required = true) String company,
                              @RequestParam(value = "abn", required = false) String abn,
                              @RequestParam(value = "address", required = true) String address) {
        int result = invoiceService.addBillTo(company, abn, address);
        if (result == -1) {
            return new Response(1, "this company has been added ！");
        }
        if (result > 0) {
            int billId = invoiceService.selectLastBillTo();
            return new Response(0, "success", billId);
        }


        return new Response(1, "fail");
    }

    //添加schoolInvoice 返回数据
    @RequestMapping(value = "/addSchool", method = RequestMethod.GET)
    @ResponseBody
    public Response addSchoolInvoice(
            @RequestParam(value = "branch", required = true) String branch,
            @RequestParam(value = "company", required = true) String company
    ) {
        String simpleBranch = "";
        InvoiceCompanyDTO invoiceCompanyDTO = invoiceService.addSchoolInvoice(branch, company);

        List<InvoiceBranchDO> branchDOS = invoiceService.selectBranch();
        if (branchDOS != null) {
            for (InvoiceBranchDO branchDO : branchDOS) {
                if (branchDO.getBranch().equals(branch)) {
                    simpleBranch = branchDO.getSimple();
                }
            }
        }
        if (simpleBranch.equals(""))
            return new Response(1, "branch error!");
        if (invoiceCompanyDTO == null)
            return new Response(1, "company error or NO data!");

		String number = invoiceService.selectInvoiceBySimple(simpleBranch.substring(simpleBranch.length() - 1), "SC"); // 2022-07-25 bugfix
        Integer newNumber = 0;
        if (number != null) {
            newNumber = Integer.valueOf(number) + 1;
        }
        String invoiceNo = "S" + sdfNo.format(Calendar.getInstance().getTime()) + newNumber + simpleBranch;
        String invoiceDate = sdfDate.format(Calendar.getInstance().getTime());

        invoiceCompanyDTO.setInvoiceNo(invoiceNo);
        invoiceCompanyDTO.setInvoiceDate(invoiceDate);
        if (invoiceCompanyDTO != null) {
            return new Response(0, invoiceCompanyDTO);
        }

        return new Response(0, "没有数据！");
    }


    //保存school invoice
    @RequestMapping(value = "/saveSchoolInvoice", method = RequestMethod.POST)
    @ResponseBody
    @Transactional
    public Response saveSchoolInvoice(@RequestBody Map paramMap) {
        try {
            String invoiceNo = (String) paramMap.get("invoiceNo");
            if (!StringUtil.isNotBlank(invoiceNo)) {
                return new Response(1, "invoiceNo is null");
            }
            String idList = Objects.toString(paramMap.get("idList"), "").trim();
            if (idList.isEmpty() || "undefined#".equals(idList)) {
                idList = "#";
            }
            String[] groups = idList.split("#", -1);
            if (groups.length != 2) {
                return new Response(1, "idList 格式错误，Normal 和 Marketing 的订单 ID 请用 # 分隔");
            }
            List<String> normalOrderIds = schoolInvoiceOrderIds(groups[0]);
            List<String> marketingOrderIds = schoolInvoiceOrderIds(groups[1]);
            List<InvoiceSchoolDescriptionDO> normal = (List<InvoiceSchoolDescriptionDO>) paramMap.get("normal");
            List<InvoiceSchoolDescriptionDO> marketing = (List<InvoiceSchoolDescriptionDO>) paramMap.get("marketing");
            boolean hasNormal = normal != null && !normal.isEmpty();
            boolean hasMarketing = marketing != null && !marketing.isEmpty();
            if (!hasNormal && !hasMarketing) {
                return new Response(1, "发票明细不能为空");
            }
            if (invoiceService.selectInvoiceNo(invoiceNo, "b_invoice_school")) {
                return new Response(1, "invoiceNo repeat!");
            }
            List<String> orderIds = new ArrayList<>(normalOrderIds);
            orderIds.addAll(marketingOrderIds);
            if (!orderIds.isEmpty()) {
                int linkedOrder = invoiceService.selectReaplceOrderId(orderIds.toArray(new String[0]), invoiceNo);
                if (linkedOrder > 0) {
                    return new Response(1, linkedOrder + "  订单已经关联了！");
                }
            }

            String marketingInvoiceNo = invoiceNo;
            if (hasNormal && hasMarketing) {
                int nextNumber = Integer.parseInt(invoiceNo.substring(6, invoiceNo.length() - 1)) + 1;
                marketingInvoiceNo = invoiceNo.substring(0, 6) + nextNumber + invoiceNo.substring(invoiceNo.length() - 1);
                if (invoiceService.selectInvoiceNo(marketingInvoiceNo, "b_invoice_school")) {
                    return new Response(1, "invoiceNo repeat!");
                }
            }
            if (hasNormal) {
                saveSchoolInvoiceGroup(paramMap, invoiceNo, "N", normal, normalOrderIds);
            }
            if (hasMarketing) {
                saveSchoolInvoiceGroup(paramMap, marketingInvoiceNo, "M", marketing, marketingOrderIds);
            }

            String tempId = Objects.toString(paramMap.get("commissionOrderTempId"), "").trim();
            if (!tempId.isEmpty()) {
                // 提前扣佣可能先开票，正式佣金订单生成前将发票号记录到临时订单。
                CommissionOrderTempDTO temp = commissionOrderService.getCommissionOrderTempById(
                        positiveInvoiceOrderId(tempId, "commissionOrderTempId"));
                if (temp == null) {
                    throw new ServiceException("临时佣金订单不存在");
                }
                temp.setInvoiceNumber(invoiceNo);
                if (commissionOrderService.updateCommissionOrderTemp(temp) <= 0) {
                    throw new ServiceException("关联临时佣金订单失败");
                }
            }
            return new Response(0, "success", hasNormal && hasMarketing ? invoiceNo + "," + marketingInvoiceNo : invoiceNo);
        } catch (DataAccessException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            ex.printStackTrace();
            return new Response(1, "参数错误", ex.getMessage());
        } catch (ServiceException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return new Response(1, ex.getMessage());
        } catch (Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            ex.printStackTrace();
            return new Response(1, "系统错误，请联系管理员！", ex.getMessage());
        }
    }

    private List<String> schoolInvoiceOrderIds(String group) throws ServiceException {
        List<String> orderIds = new ArrayList<>();
        for (String value : group.split(",")) {
            String id = value.trim();
            if (!id.isEmpty()) {
                orderIds.add(Integer.toString(positiveInvoiceOrderId(id, "idList")));
            }
        }
        return orderIds;
    }

    private int positiveInvoiceOrderId(String value, String field) throws ServiceException {
        try {
            int id = Integer.parseInt(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // 统一返回非法订单 ID 的参数提示。
        }
        throw new ServiceException(field + " 中的订单 ID 必须为正整数");
    }

    private void saveSchoolInvoiceGroup(Map paramMap, String invoiceNo, String flag,
                                        List<InvoiceSchoolDescriptionDO> description, List<String> orderIds)
            throws ServiceException {
        paramMap.put("invoiceNo", invoiceNo);
        paramMap.put("flag", flag);
        if (invoiceService.saveSchoolInvoice(paramMap, description) <= 0) {
            throw new ServiceException("保存发票失败");
        }
        if (!orderIds.isEmpty() && invoiceService.relationCommissionOrder(orderIds.toArray(new String[0]), invoiceNo,
                (String) paramMap.get("invoiceDate")) != -1) {
            throw new ServiceException("关联佣金订单失败");
        }
    }


    //打印pdf
    @RequestMapping(value = "/pdfPrint", method = RequestMethod.GET)
    @ResponseBody
    public Response pdfPrint(
            @RequestParam(value = "invoiceNo", required = true) String invoiceNo,
            @RequestParam(value = "invoiceIds", required = true) String invoiceIds,
            @RequestParam(value = "marketing", required = false) String marketing,
            HttpServletRequest req, HttpServletResponse resp) throws FileNotFoundException, ServiceException {

        super.setGetHeader(resp);
//        String fileName = ResourceUtils.getURL("classpath:").getPath();
        String fileName = null;
        Response response = invoiceService.pdfPrint(invoiceNo, invoiceIds, fileName, false);
        if (StringUtil.isNotEmpty(response.getMessage()))
            response.setMessage("/statics" + response.getMessage());
        return response;
    }

    //更改invoice
    @RequestMapping(value = "/update", method = RequestMethod.POST)
    @ResponseBody
    public Response update(@RequestBody Map paramMap) {
        try {
            if (StringUtil.isNotEmpty((String) paramMap.get("billto_id"))) {
                //System.out.println("SC");
                return new Response(0, invoiceService.updateSCInvoice(paramMap));

            } else if (StringUtil.isEmpty((String) paramMap.get("billto_id"))) {
                //System.out.println("SF");
                return new Response(0, invoiceService.updateSFInvoice(paramMap));
            }
            return new Response(0, "fail");
        }catch (ServiceException e){
            return new Response(1, e.getMessage());
        }catch (Exception e){
            e.printStackTrace();
            return new Response(1, "系统错误！");
        }
    }
    
	@RequestMapping(value = "/confirm", method = RequestMethod.GET)
	@ResponseBody
	public Response<Integer> confirm(@RequestParam(value = "invoiceNo", required = true) String invoiceNo,
			HttpServletRequest request) {
		try {
			AdminUserLoginInfo adminUserLoginInfo = getAdminUserLoginInfo(request);
			if (adminUserLoginInfo != null && "KJ".equalsIgnoreCase(adminUserLoginInfo.getApList())) {
				LOG.info("发票确认.(username=" + adminUserLoginInfo.getUsername() + ",invoiceNo=" + invoiceNo + ")");
				return new Response<Integer>(0, null, commissionOrderService.confirmByInvoiceNo(invoiceNo));
			} else
				return new Response<Integer>(1, "仅限会计操作！");
		} catch (ServiceException e) {
			return new Response<Integer>(1, e.getMessage());
		}
	}

}
