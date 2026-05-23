package com.rippletalk.filter;

import com.rippletalk.config.ApiVersionConstants;
import com.rippletalk.service.RateLimiterService;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class RateLimitingFilter implements Filter {

    private final RateLimiterService rateLimiterService;

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest  request  = (HttpServletRequest)  req;
        HttpServletResponse response = (HttpServletResponse) res;

        String path     = request.getServletPath();
        String clientId = resolveClientId(request);
        RateLimiterService.LimitType limitType = resolveLimitType(path);

        ConsumptionProbe probe = rateLimiterService.tryConsume(clientId, limitType);

        response.setHeader("X-Rate-Limit-Remaining",
                String.valueOf(probe.getRemainingTokens()));
        response.setHeader("X-Rate-Limit-Retry-After-Seconds",
                String.valueOf(probe.getNanosToWaitForRefill() / 1_000_000_000L));

        if (!probe.isConsumed()) {
            long retryAfter = probe.getNanosToWaitForRefill() / 1_000_000_000L;
            log.warn("Rate limit hit — client: {}, path: {}, retry-after: {}s",
                    clientId, path, retryAfter);

            response.setStatus(429);
            response.setContentType("application/json");
            response.getWriter().write("""
                {
                    "status": 429,
                    "error": "Too Many Requests",
                    "message": "Rate limit exceeded. Please retry after %d second(s).",
                    "retryAfterSeconds": %d
                }
                """.formatted(retryAfter, retryAfter));
            return;
        }

        chain.doFilter(request, response);
    }


    /**
     * Use the authenticated user's identity if available; fall back to real IP.
     * The real IP is extracted from {@code X-Forwarded-For} when behind a proxy.
     */
    private String resolveClientId(HttpServletRequest request) {
        String userId = (String) request.getAttribute("userId");
        if (userId != null) return userId;

        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private RateLimiterService.LimitType resolveLimitType(String path) {
        if (path.startsWith(ApiVersionConstants.V1_AUTH + "/")
         || path.equals(ApiVersionConstants.V1_AUTH))
            return RateLimiterService.LimitType.AUTH;
        if (path.startsWith(ApiVersionConstants.V1_MESSAGES + "/")
         || path.startsWith("/app/"))
            return RateLimiterService.LimitType.MESSAGE;
        return RateLimiterService.LimitType.API;
    }
}
