package org.zhinanzhen.b.openapi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.zhinanzhen.tb.controller.Response;
import org.zhinanzhen.tb.service.AdminUserService;
import org.zhinanzhen.tb.service.ServiceException;

import javax.servlet.http.HttpServletResponse;

/** 使用 tb_admin_user 的后台账号密码签发对外接口 Token。 */
@RestController
@RequestMapping("/openapi/auth")
public class OpenAuthController {

    private static final Logger LOG = LoggerFactory.getLogger(OpenAuthController.class);

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private OpenTokenService tokenService;

    @RequestMapping(value = "/token", method = RequestMethod.POST)
    public Response<OpenTokenResponse> token(@RequestParam(value = "username", required = false) String username,
                                             @RequestParam(value = "password", required = false) String password,
                                             HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        if (username == null || username.trim().isEmpty() || password == null || password.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return new Response<>(1, "username和password不能为空", null);
        }

        String normalizedUsername = username.trim();
        try {
            // 复用后台登录逻辑，包括 MD5 密码校验、账号禁用和关联角色状态检查。
            int adminUserId = adminUserService.login(normalizedUsername, password);
            if (adminUserId == 0) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return new Response<>(1, "账号或密码错误", null);
            }
            if (adminUserId < 0) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return new Response<>(1, "账号已禁用或关联角色不可用", null);
            }
            return new Response<>(0, "认证成功", tokenService.issue(adminUserId, normalizedUsername));
        } catch (ServiceException e) {
            LOG.warn("对外接口认证失败: {}", e.getMessage());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return new Response<>(1, "认证服务暂时不可用", null);
        } catch (RuntimeException e) {
            LOG.error("对外接口Token持久化失败", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return new Response<>(1, "认证服务暂时不可用", null);
        }
    }
}
