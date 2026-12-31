package org.zhinanzhen.b.web;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.function.LongSupplier;

/**
 * 整个后台实例共享同步请求额度，在 MVC 解析请求体与访问数据库前进行准入判断。
 * 同时限制平均请求速率、突发数量和在途请求数；多实例各自计数。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 50)
public class SyncRateLimitFilter extends OncePerRequestFilter {
    // 每秒补充令牌数、令牌桶容量、同时处理上限，默认依次为 8、4、4。
    private final int qps;
    private final int burst;
    private final int maxActive;
    private final LongSupplier clock;
    private long last;
    // tokens 表示剩余令牌，active 表示已放行但尚未返回的请求。
    private double tokens;
    private int active;

    @Autowired
    public SyncRateLimitFilter(@Value("${cloud.sync.limit.qps:8}") int qps,
                               @Value("${cloud.sync.limit.burst:4}") int burst,
                               @Value("${cloud.sync.limit.concurrent:4}") int maxActive) {
        this(qps, burst, maxActive, System::nanoTime);
    }

    SyncRateLimitFilter(int qps, int burst, int maxActive, LongSupplier clock) {
        if (qps < 1 || burst < 1 || maxActive < 1) throw new IllegalArgumentException("Invalid sync limit");
        this.qps = qps;
        this.burst = burst;
        this.tokens = burst;
        this.maxActive = maxActive;
        this.clock = clock;
        this.last = clock.getAsLong();
    }

    @Override
    /** 同步专用接口全纳入，共享接口只纳入带 X-Cloud-Sync 标记的桌面请求。 */
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equals(request.getMethod())) return true;
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if ("/externalInterface/syncBootstrap".equals(path) || "/externalInterface/syncLookup".equals(path)
                || "/externalInterface/batchUpsertCloudDiskFiles".equals(path)) return false;
        return !"1".equals(request.getHeader("X-Cloud-Sync")) ||
                !("/externalInterface/getUserData".equals(path) || "/cloudDisk/initializationFolder".equals(path));
    }

    /** 单调时钟计算补充量，同步检查并扣除名额，避免并发请求超发。 */
    private synchronized boolean admit() {
        long now = clock.getAsLong();
        tokens = Math.min(burst, tokens + (now - last) * (double) qps / 1_000_000_000D);
        last = now;
        if (active >= maxActive || tokens < 1) return false;
        tokens -= 1;
        active++;
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        // 额度不足立即返回 429，不在服务器内部排队占用工作线程和连接池。
        if (!admit()) {
            response.setStatus(429);
            response.setHeader("Retry-After", "2");
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":429,\"message\":\"Sync busy, retry later\"}");
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            // 正常返回或抛异常都释放并发名额；已消耗的令牌按时间自然补充。
            synchronized (this) { active--; }
        }
    }
}
