package org.zhinanzhen.b.service.impl;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.dao.VisaOfficialDao;
import org.zhinanzhen.b.dao.ServiceOrderDAO;
import org.zhinanzhen.b.dao.pojo.ServiceOrderDO;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.b.service.pojo.VisaOfficialDTO;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.service.ServiceException;

/** Keeps a Token status change and its official commission in one transaction. */
@Service
public class TokenServiceOrderCommissionFlow {
    @Resource private VisaOfficialDao visaOfficialDao;
    @Resource private ServiceOrderService serviceOrderService;
    @Resource private ServiceOrderDAO serviceOrderDao;
    @Resource private VisaOfficialCompletionSettlement completionSettlement;

    public static boolean isCommissionState(String state) {
        return ServiceOrderSettlementRules.isSettlementState(state);
    }

    @Transactional(rollbackFor = Exception.class)
    public Response<Integer> updateAndCreate(int id, Supplier<Response<Integer>> update,
            Function<ServiceOrderDTO, Response<List<VisaOfficialDTO>>> create) throws ServiceException {
        // All Token retries for this order share the database lock, including across JVMs.
        if (visaOfficialDao.lockCompletionPhaseOrder(id) == null)
            throw failure("服务订单不存在,修改失败.");
        ServiceOrderDO previousOrder = serviceOrderDao.getServiceOrderById(id);
        if (previousOrder == null)
            throw failure("服务订单不存在,修改失败.");
        String previousState = previousOrder.getState();
        Response<Integer> result = update.get();
        if (result == null || result.getCode() != 0)
            throw failure(result == null ? "服务订单修改失败。" : result.getMessage());
        ServiceOrderDTO order = serviceOrderService.getServiceOrderById(id);
        if (order == null)
            throw failure("服务订单不存在,修改失败.");
        if (order.getState() != null && !order.getState().equalsIgnoreCase(previousState))
            ServiceOrderSettlementRules.validateStateChange(order, order.getState(), serviceOrderDao);
        if (!isCommissionState(order.getState()) || !ServiceOrderSettlementRules.isEligible(order, serviceOrderDao))
            return result;
        if (order.getOfficialId() <= 0)
            throw failure("服务订单未分配文案，无法自动创建文案佣金订单。");
        Response<List<VisaOfficialDTO>> created = create.apply(order);
        // Always invoke settlement for both statuses; the downstream flow decides whether
        // this is a second settlement or an already settled order.
        boolean alreadyCreated = created != null && created.getCode() != 0 && created.getMessage() != null
                && created.getMessage().contains("已创建过佣金订单");
        if (!alreadyCreated && (created == null || created.getCode() != 0
                || visaOfficialDao.findVisaIdForOrderForUpdate(id, null) == null)) {
            String reason = created == null ? "未返回创建结果" : created.getMessage();
            throw failure("文案佣金订单自动创建失败："
                    + (reason == null || reason.trim().isEmpty() ? "未生成佣金记录" : reason));
        }
        if ("COMPLETE".equalsIgnoreCase(order.getState()))
            completionSettlement.settleLongTermVisa(order);
        return result;
    }

    private ServiceException failure(String message) {
        ServiceException error = new ServiceException(message);
        error.setCode(1);
        return error;
    }
}
