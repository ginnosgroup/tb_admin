package org.zhinanzhen.b.service.impl;

import java.util.List;
import org.zhinanzhen.b.dao.ServiceOrderDAO;
import org.zhinanzhen.b.dao.pojo.ServiceOrderDO;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.tb.service.ServiceException;

/** Shared parent/child rules for status changes and official commission settlement. */
public final class ServiceOrderSettlementRules {
    private ServiceOrderSettlementRules() { }

    public static boolean isSettlementState(String state) {
        return "APPLY".equalsIgnoreCase(state) || "COMPLETE".equalsIgnoreCase(state);
    }

    public static void validateStateChange(ServiceOrderDTO order, String state, ServiceOrderDAO dao)
            throws ServiceException {
        // 留学父子订单按留学流程流转，不适用签证父单的状态限制。
        if (state == null || "PENDING".equalsIgnoreCase(state) || "REVIEW".equalsIgnoreCase(state)
                || "OVST".equalsIgnoreCase(order.getType()))
            return;
        if (isParentOrder(order, dao)) {
            ServiceException error = new ServiceException("父订单仅允许修改为PENDING或REVIEW，请操作对应子订单。");
            error.setCode(1);
            throw error;
        }
    }

    public static boolean isEligible(ServiceOrderDTO order, ServiceOrderDAO dao) {
        if (isParentOrder(order, dao))
            return false;
        ServiceOrderDO parent = findParent(order, dao);
        if (parent != null) {
            String pack = order.getServicePackage() == null ? null : order.getServicePackage().getType();
            if ("SIV".equalsIgnoreCase(parent.getType()))
                return "VA".equalsIgnoreCase(pack) || "EOI".equalsIgnoreCase(pack)
                        || "ROI".equalsIgnoreCase(pack);
            if ("NSV".equalsIgnoreCase(parent.getType()))
                return "VA".equalsIgnoreCase(pack) || "TM".equalsIgnoreCase(pack);
        }
        // Other parent/child orders follow the ordinary VISA/consultation settlement flow.
        return "VISA".equalsIgnoreCase(order.getType()) || "ZX".equalsIgnoreCase(order.getType());
    }

    private static ServiceOrderDO findParent(ServiceOrderDTO order, ServiceOrderDAO dao) {
        ServiceOrderDO parent = null;
        if (order.getApplicantParentId() > 0 && order.getApplicantParentId() != order.getId())
            parent = dao.getServiceOrderById(order.getApplicantParentId());
        // Historical SIV/NSV children may only have parent_id populated.
        if (parent == null && order.getParentId() > 0 && order.getParentId() != order.getId())
            parent = dao.getServiceOrderById(order.getParentId());
        return parent;
    }

    private static boolean isParentOrder(ServiceOrderDTO order, ServiceOrderDAO dao) {
        if (("SIV".equalsIgnoreCase(order.getType()) || "NSV".equalsIgnoreCase(order.getType()))
                && findParent(order, dao) == null)
            return true;
        return hasOrders(dao.listByApplicantParentId(order.getId()))
                || hasOrders(dao.listByParentId(order.getId()));
    }

    private static boolean hasOrders(List<ServiceOrderDO> orders) {
        return orders != null && !orders.isEmpty();
    }
}
