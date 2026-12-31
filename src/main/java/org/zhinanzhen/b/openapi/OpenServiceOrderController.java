package org.zhinanzhen.b.openapi;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.zhinanzhen.b.service.ServiceOrderService;
import org.zhinanzhen.b.service.pojo.ServiceOrderDTO;
import org.zhinanzhen.b.service.pojo.ant.Sorter;
import org.zhinanzhen.tb.controller.ListResponse;
import org.zhinanzhen.tb.service.ServiceException;

import javax.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 对外提供只读服务订单数据，认证由 OpenApiTokenFilter 统一完成。
 * 查询条件沿用后台订单列表，但不复用后台登录会话及角色数据范围。
 */
@RestController
@RequestMapping("/openapi/service-orders")
public class OpenServiceOrderController {

    private static final Logger LOG = LoggerFactory.getLogger(OpenServiceOrderController.class);
    private static final int MAX_PAGE_SIZE = 200;

    @Autowired
    private ServiceOrderService serviceOrderService;

    @RequestMapping(value = "/list", method = RequestMethod.GET)
    public ListResponse<List<ServiceOrderDTO>> list(@ModelAttribute ServiceOrderQueryRequest query,
                                                    HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if (query.getPageNum() == null || query.getPageNum() < 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return failure(query.getPageSize(), "pageNum必须为大于等于0的整数");
        }
        if (query.getPageSize() == null || query.getPageSize() <= 0 || query.getPageSize() > MAX_PAGE_SIZE) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return failure(query.getPageSize(), "pageSize必须为1到200之间的整数");
        }

        try {
            if (query.getId() != null && query.getId() > 0) {
                ServiceOrderDTO order = serviceOrderService.getServiceOrderById(query.getId());
                List<ServiceOrderDTO> orders = order == null
                        ? Collections.<ServiceOrderDTO>emptyList()
                        : Collections.singletonList(order);
                return new ListResponse<>(true, query.getPageSize(), orders.size(), orders, "查询成功");
            }

            List<String> stateList = split(query.getState());
            List<Integer> adviserRegionIds = positiveIdToList(query.getAdviserRegionId());
            List<Integer> officialRegionIds = positiveIdToList(query.getOfficialRegionId());
            Sorter sorter = parseSorter(query.getSorter());

            int total = serviceOrderService.countServiceOrder(
                    query.getType(), null, null, stateList, null, null,
                    null, query.getStartMaraApprovalDate(), query.getEndMaraApprovalDate(),
                    query.getStartOfficialApprovalDate(), query.getEndOfficialApprovalDate(),
                    query.getStartReadcommittedDate(), query.getEndReadcommittedDate(),
                    query.getStartFinishDate(), query.getEndFinishDate(), adviserRegionIds, officialRegionIds,
                    query.getUserId(), query.getUserName(), query.getApplicantName(), query.getMaraId(),
                    query.getAdviserId(), query.getOfficialId(), null, 0, 0, false, query.getServiceId(),
                    null, null, null, query.getIsSettle(), null, query.getCourseId(), null, null, null, null);

            List<ServiceOrderDTO> orders = serviceOrderService.listServiceOrder(
                    query.getType(), null, null, stateList, null, null,
                    null, query.getStartMaraApprovalDate(), query.getEndMaraApprovalDate(),
                    query.getStartOfficialApprovalDate(), query.getEndOfficialApprovalDate(),
                    query.getStartReadcommittedDate(), query.getEndReadcommittedDate(),
                    query.getStartFinishDate(), query.getEndFinishDate(), adviserRegionIds, officialRegionIds,
                    query.getUserId(), query.getUserName(), query.getApplicantName(), query.getMaraId(),
                    query.getAdviserId(), query.getOfficialId(), null, 0, 0, false, query.getPageNum(),
                    query.getPageSize(), sorter, query.getServiceId(), null, null, null, query.getIsSettle(),
                    null, query.getCourseId(), null, null, null, null, false);
            if (orders == null) {
                orders = new ArrayList<>();
            }
            return new ListResponse<>(true, query.getPageSize(), total, orders, "查询成功");
        } catch (ServiceException e) {
            LOG.warn("对外服务订单查询失败: {}", e.getMessage());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return failure(query.getPageSize(), e.getMessage());
        } catch (JSONException | IllegalArgumentException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return failure(query.getPageSize(), "查询参数格式错误，请检查sorter");
        } catch (RuntimeException e) {
            LOG.error("对外服务订单查询出现异常", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return failure(query.getPageSize(), "服务订单查询失败");
        }
    }

    private List<String> split(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return new ArrayList<>(Arrays.asList(value.split(",")));
    }

    private List<Integer> positiveIdToList(Integer id) {
        return id != null && id > 0 ? Collections.singletonList(id) : null;
    }

    private Sorter parseSorter(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return JSON.parseObject(value.replace("adviser,name", "adviserName"), Sorter.class);
    }

    private ListResponse<List<ServiceOrderDTO>> failure(Integer pageSize, String message) {
        return new ListResponse<>(false, pageSize == null ? 0 : pageSize, 0, null, message);
    }
}
