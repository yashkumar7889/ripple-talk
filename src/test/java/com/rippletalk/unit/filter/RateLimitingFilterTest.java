package com.rippletalk.unit.filter;

import com.rippletalk.filter.RateLimitingFilter;
import com.rippletalk.service.RateLimiterService;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RateLimitingFilter — servlet behaviour")
class RateLimitingFilterTest {

    @Mock private RateLimiterService svc;
    @Mock private FilterChain        chain;
    @Mock private ConsumptionProbe   allowed;
    @Mock private ConsumptionProbe   blocked;

    @InjectMocks private RateLimitingFilter filter;

    @BeforeEach
    void stubs() {
        when(allowed.isConsumed()).thenReturn(true);
        when(allowed.getRemainingTokens()).thenReturn(99L);
        when(allowed.getNanosToWaitForRefill()).thenReturn(0L);

        when(blocked.isConsumed()).thenReturn(false);
        when(blocked.getRemainingTokens()).thenReturn(0L);
        when(blocked.getNanosToWaitForRefill()).thenReturn(30_000_000_000L); // 30 s
    }


    @Nested @DisplayName("when token is available")
    class Allowed {

        @Test @DisplayName("calls next filter in chain")
        void passesThrough() throws Exception {
            when(svc.tryConsume(anyString(), any())).thenReturn(allowed);
            MockHttpServletRequest  req = new MockHttpServletRequest("GET", "/api/users/me");
            MockHttpServletResponse res = new MockHttpServletResponse();

            filter.doFilter(req, res, chain);

            verify(chain).doFilter(req, res);
        }

        @Test @DisplayName("sets X-Rate-Limit-Remaining header")
        void setsRemainingHeader() throws Exception {
            when(svc.tryConsume(anyString(), any())).thenReturn(allowed);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("GET", "/api/users/me"), res, chain);

            assertThat(res.getHeader("X-Rate-Limit-Remaining")).isEqualTo("99");
        }
    }


    @Nested @DisplayName("when rate limit is exceeded")
    class Blocked {

        @Test @DisplayName("returns HTTP 429 and does NOT call next filter")
        void returns429() throws Exception {
            when(svc.tryConsume(anyString(), any())).thenReturn(blocked);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"), res, chain);

            assertThat(res.getStatus()).isEqualTo(429);
            verify(chain, never()).doFilter(any(), any());
        }

        @Test @DisplayName("response body is JSON with retryAfterSeconds")
        void jsonBody() throws Exception {
            when(svc.tryConsume(anyString(), any())).thenReturn(blocked);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"), res, chain);

            assertThat(res.getContentType()).contains("application/json");
            assertThat(res.getContentAsString()).contains("retryAfterSeconds");
        }

        @Test @DisplayName("sets X-Rate-Limit-Retry-After-Seconds to 30")
        void retryAfterHeader() throws Exception {
            when(svc.tryConsume(anyString(), any())).thenReturn(blocked);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"), res, chain);

            assertThat(res.getHeader("X-Rate-Limit-Retry-After-Seconds")).isEqualTo("30");
        }
    }


    @Nested @DisplayName("limit type routing by path")
    class Routing {

        @Test @DisplayName("/api/v1/auth/ → AUTH type")
        void authPath() throws Exception {
            when(svc.tryConsume(anyString(), eq(RateLimiterService.LimitType.AUTH)))
                    .thenReturn(allowed);
            filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"),
                    new MockHttpServletResponse(), chain);
            verify(svc).tryConsume(anyString(), eq(RateLimiterService.LimitType.AUTH));
        }

        @Test @DisplayName("/api/v1/messages/ → MESSAGE type")
        void messagePath() throws Exception {
            when(svc.tryConsume(anyString(), eq(RateLimiterService.LimitType.MESSAGE)))
                    .thenReturn(allowed);
            filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/messages/conversation/abc"),
                    new MockHttpServletResponse(), chain);
            verify(svc).tryConsume(anyString(), eq(RateLimiterService.LimitType.MESSAGE));
        }

        @Test @DisplayName("/api/v1/groups/ → API type")
        void groupPath() throws Exception {
            when(svc.tryConsume(anyString(), eq(RateLimiterService.LimitType.API)))
                    .thenReturn(allowed);
            filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/groups/abc"),
                    new MockHttpServletResponse(), chain);
            verify(svc).tryConsume(anyString(), eq(RateLimiterService.LimitType.API));
        }
    }


    @Nested @DisplayName("client ID resolution")
    class ClientId {

        @Test @DisplayName("uses first IP from X-Forwarded-For when present")
        void usesXFF() throws Exception {
            when(svc.tryConsume(eq("10.0.0.1"), any())).thenReturn(allowed);
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/groups/x");
            req.addHeader("X-Forwarded-For", "10.0.0.1, 192.168.1.1");
            filter.doFilter(req, new MockHttpServletResponse(), chain);
            verify(svc).tryConsume(eq("10.0.0.1"), any());
        }

        @Test @DisplayName("falls back to remoteAddr when X-Forwarded-For absent")
        void fallsBackToRemote() throws Exception {
            when(svc.tryConsume(eq("127.0.0.1"), any())).thenReturn(allowed);
            filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/groups/x"),
                    new MockHttpServletResponse(), chain);
            verify(svc).tryConsume(eq("127.0.0.1"), any());
        }
    }
}
