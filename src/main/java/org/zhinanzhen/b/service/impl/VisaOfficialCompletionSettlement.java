package org.zhinanzhen.b.service.impl;

import com.alibaba.fastjson.JSONArray;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Resource;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.dao.*;
import org.zhinanzhen.b.dao.pojo.*;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.b.service.pojo.ServicePackagePriceV2DTO;
import org.zhinanzhen.tb.service.ServiceException;

/** COMPLETE settlement shared by the workflow and the Token entry point. */
@Service
public class VisaOfficialCompletionSettlement {
    @Resource private VisaOfficialDao visaOfficialDao;
    @Resource private ServiceDAO serviceDao;
    @Resource private OfficialDAO officialDao;
    @Resource private ServiceOrderDAO serviceOrderDao;
    @Resource private ServicePackagePriceDAO servicePackagePriceDao;
    @Resource private VisaDAO visaDao;

    @Transactional(rollbackFor = Exception.class)
    public boolean settleLongTermVisa(ServiceOrderDTO order) throws ServiceException {
        if (!"VISA".equalsIgnoreCase(order.getType()) || order.getParentId() > 0
                || order.getApplicantParentId() > 0
                || (order.getCompletionPhase() != null && !order.getCompletionPhase().isEmpty()))
            return false;
        ServiceDO service = serviceDao.getServiceById(order.getServiceId());
        if (service == null)
            throw failure("服务配置不存在，无法完成文案佣金结算。");
        if (!service.isLongTime())
            return false;

        // Both entry points take the same lock, then perform a fresh read of all periods.
        if (visaOfficialDao.lockCompletionPhaseOrder(order.getId()) == null)
            throw failure("服务订单不存在，无法完成文案佣金结算。");
        List<VisaOfficialDO> existing = visaOfficialDao.listForCompletionSettlement(order.getId());
        for (VisaOfficialDO visa : existing) {
            if (visa.getInstallmentNum() >= 2)
                return true;
        }
        if (existing.isEmpty())
            throw failure("未找到长期签证第一期文案佣金订单，无法生成第二期。");

        OfficialDO official = officialDao.getOfficialById(order.getOfficialId());
        if (official == null)
            throw failure("文案不存在，无法完成文案佣金结算。");
        // The original workflow copies the most recently created first-period record.
        VisaOfficialDO first = existing.get(existing.size() - 1);
        VisaOfficialDO second = new VisaOfficialDO();
        BeanUtils.copyProperties(first, second);
        second.setId(0);
        second.setInstallmentNum(2);
        second.setInstallment(2);
        second.setCommissionState("DJY");
        second.setKjApprovalDate(null);

        String code = service.getCode() == null ? "" : service.getCode();
        if (official.getRegionId() == 1000034 && !code.contains("820") && !code.contains("309")) {
            // Preserve the workflow's Chengdu remaining-balance calculation.
            double received = 0;
            for (VisaDO receipt : visaDao.listVisaByServiceOrderId(order.getId()))
                received += receipt.getAmount();
            double base = received / 1.1;
            double boundCost = 0;
            for (Integer serviceId : serviceOrderDao.listBybindingOrder(order.getId())) {
                ServicePackagePriceDO price = servicePackagePriceDao.getByServiceId(serviceId);
                if (price == null)
                    throw failure("绑定服务佣金配置不存在，无法完成文案佣金结算。");
                boundCost += price.getCostPrince();
            }
            base -= boundCost;
            for (VisaOfficialDO visa : existing) {
                if (visa.getCommissionAmount() == null)
                    throw failure("已有文案佣金订单的计佣金额为空，无法生成第二期。");
                base -= visa.getCommissionAmount();
            }
            second.setPerAmount(received);
            second.setCommissionAmount(base);
            second.setPredictCommissionAmount(base);
            second.setPredictCommission(base * completionRate(order.getServiceId(), official.getGradeId()) / 100);
            second.setPredictCommissionCNY(second.getPredictCommission() * second.getExchangeRate());
        }

        if (visaOfficialDao.addVisa(second) <= 0)
            throw failure("长期签证第二期文案佣金订单创建失败。");
        if (first.getHandlingDate() != null
                && visaOfficialDao.updateHandlingDate(second.getId(), first.getHandlingDate()) <= 0)
            throw failure("长期签证第二期文案佣金日期保存失败。");
        for (VisaOfficialDO visa : existing) {
            if (visaOfficialDao.markFirstCompletionSettlement(visa.getId(), order.getId()) <= 0)
                throw failure("长期签证第一期文案佣金状态保存失败。");
        }
        return true;
    }

    private double completionRate(int serviceId, int gradeId) throws ServiceException {
        ServicePackagePriceDO price = servicePackagePriceDao.getByServiceId(serviceId);
        if (price == null || price.getRulerV2() == null)
            throw failure("服务佣金规则未配置，无法生成第二期。");
        Double rate = null;
        List<ServicePackagePriceV2DTO> rules = JSONArray.parseArray(price.getRulerV2(), ServicePackagePriceV2DTO.class);
        if (rules != null) {
            for (ServicePackagePriceV2DTO rule : rules) {
                if (rule.getOfficialGrades() != null
                        && Arrays.asList(rule.getOfficialGrades().split(",")).contains(String.valueOf(gradeId)))
                    rate = rule.getRate();
            }
        }
        if (rate == null)
            throw failure("文案等级对应的佣金提点未配置，无法生成第二期。");
        return rate;
    }

    private ServiceException failure(String message) {
        ServiceException error = new ServiceException(message);
        error.setCode(1);
        return error;
    }
}
