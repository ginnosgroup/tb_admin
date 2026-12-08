package org.zhinanzhen.b.service.impl;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Resource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.zhinanzhen.b.dao.VisaDAO;
import org.zhinanzhen.b.dao.VisaOfficialDao;
import org.zhinanzhen.b.dao.pojo.VisaDO;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.b.service.pojo.VisaDTO;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.service.ServiceException;

/** Token equivalent of next_flow(REVIEW), followed by the frontend's visa/add. */
@Service
public class TokenServiceOrderReviewFlow {
    @Resource private VisaOfficialDao visaOfficialDao;
    @Resource private VisaDAO visaDAO;
    @Resource private ServiceOrderService serviceOrderService;

    @Transactional(rollbackFor = Exception.class)
    public Response<Integer> updateAndReview(int id, Supplier<Response<Integer>> update,
            Supplier<Response<ServiceOrderDTO>> review,
            Function<ServiceOrderDTO, Response<List<VisaDTO>>> create) throws ServiceException {
        // Serialize REVIEW retries with the existing Token APPLY/COMPLETE flow.
        if (visaOfficialDao.lockCompletionPhaseOrder(id) == null)
            throw failure("服务订单不存在,修改失败.");
        Response<Integer> updated = update.get();
        if (updated == null || updated.getCode() != 0)
            throw failure(updated == null ? "服务订单修改失败。" : updated.getMessage());
        Response<ServiceOrderDTO> reviewed = review.get();
        if (reviewed == null || reviewed.getCode() != 0)
            throw failure(reviewed == null ? "服务订单提交审核失败。" : reviewed.getMessage());
        ServiceOrderDTO order = serviceOrderService.getServiceOrderById(id);
        if (order == null || !"REVIEW".equalsIgnoreCase(order.getState()))
            throw failure("服务订单未成功进入REVIEW状态。");
        if (!shouldCreateVisa(order) || hasVisa(id))
            return updated;
        Response<List<VisaDTO>> created = create.apply(order);
        if (created == null || created.getCode() != 0 || created.getData() == null
                || created.getData().isEmpty() || !hasVisa(id)) {
            String reason = created == null ? null : created.getMessage();
            throw failure("签证佣金订单自动创建失败："
                    + (reason == null || reason.trim().isEmpty() ? "未生成佣金记录" : reason));
        }
        return updated;
    }

    private boolean shouldCreateVisa(ServiceOrderDTO order) {
        // Current order lists create VISA commission for main orders, and ZX on REVIEW.
        boolean supported = "ZX".equalsIgnoreCase(order.getType())
                || ("VISA".equalsIgnoreCase(order.getType())
                    && order.getApplicantParentId() <= 0 && order.getParentId() <= 0);
        return supported && order.isPay() && !order.isSubmitted();
    }

    private boolean hasVisa(int id) {
        List<VisaDO> visas = visaDAO.listVisaByServiceOrderId(id);
        return visas != null && !visas.isEmpty();
    }

    private ServiceException failure(String message) {
        ServiceException error = new ServiceException(message);
        error.setCode(1);
        return error;
    }
}
