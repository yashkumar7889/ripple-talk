package com.rippletalk.integration.ratelimit;

import com.rippletalk.model.User;
import com.rippletalk.service.RateLimiterService;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Rate limiting workflow — 429 responses and header assertions")
class RateLimitWorkflowTest extends BaseIntegrationTest {

    @Autowired
    private RateLimiterService rateLimiterService;

    private User   alice;
    private String aliceToken;

    @Override
    protected void extraSetup() {
        alice      = persistUser("alice", "alice@example.com");
        aliceToken = bearerToken(alice);

        // Use small capacities so tests can exhaust buckets without hammering
        ReflectionTestUtils.setField(rateLimiterService, "apiCapacity",        3);
        ReflectionTestUtils.setField(rateLimiterService, "apiRefillSeconds",   60);
        ReflectionTestUtils.setField(rateLimiterService, "authCapacity",       3);
        ReflectionTestUtils.setField(rateLimiterService, "authRefillSeconds",  60);
    }


    @Nested
    @DisplayName("Response headers")
    class Headers {

        @Test
        @DisplayName("X-Rate-Limit-Remaining is present on every response")
        void remainingHeaderPresent() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);

            mockMvc.perform(get("/api/v1/messages/conversation/some-id")
                            .header("Authorization", aliceToken))
                    .andExpect(header().exists("X-Rate-Limit-Remaining"));
        }

        @Test
        @DisplayName("X-Rate-Limit-Remaining decrements with each request")
        void remainingDecrementsPerRequest() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);
            User bob = persistUser("bob", "bob@example.com");

            String first = mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andReturn().getResponse().getHeader("X-Rate-Limit-Remaining");

            String second = mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andReturn().getResponse().getHeader("X-Rate-Limit-Remaining");

            assertThat(Integer.parseInt(second)).isLessThan(Integer.parseInt(first));
        }

        @Test
        @DisplayName("X-Rate-Limit-Retry-After-Seconds is 0 while not rate-limited")
        void retryAfterZeroWhileNotLimited() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);

            mockMvc.perform(get("/api/v1/messages/conversation/some-id")
                            .header("Authorization", aliceToken))
                    .andExpect(header().string("X-Rate-Limit-Retry-After-Seconds", "0"));
        }
    }


    @Nested
    @DisplayName("HTTP 429 — Too Many Requests")
    class TooManyRequests {

        @Test
        @DisplayName("429 after exhausting API tier bucket")
        void returns429AfterExhaustion() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);

            // Exhaust the 3-request API bucket
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/v1/messages/conversation/any")
                        .header("Authorization", aliceToken));
            }

            // Next call must be rate-limited
            mockMvc.perform(get("/api/v1/messages/conversation/any")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.retryAfterSeconds").isNumber())
                    .andExpect(jsonPath("$.error").value("Too Many Requests"));
        }

        @Test
        @DisplayName("429 response body is valid JSON")
        void responseBodyIsJson() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/v1/messages/conversation/any")
                        .header("Authorization", aliceToken));
            }

            mockMvc.perform(get("/api/v1/messages/conversation/any")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(content().contentType(org.springframework.http.MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.status").value(429))
                    .andExpect(jsonPath("$.message").isString());
        }

        @Test
        @DisplayName("Retry-After header is positive after exhaustion")
        void retryAfterPositiveWhenLimited() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/v1/messages/conversation/any")
                        .header("Authorization", aliceToken));
            }

            String retryAfter = mockMvc.perform(get("/api/v1/messages/conversation/any")
                            .header("Authorization", aliceToken))
                    .andReturn().getResponse().getHeader("X-Rate-Limit-Retry-After-Seconds");

            assertThat(Integer.parseInt(retryAfter)).isPositive();
        }
    }


    @Nested
    @DisplayName("Bucket reset — access restored after reset()")
    class BucketReset {

        @Test
        @DisplayName("requests succeed again after bucket is reset")
        void successAfterReset() throws Exception {
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);
            for (int i = 0; i < 3; i++) {
                mockMvc.perform(get("/api/v1/messages/conversation/any")
                        .header("Authorization", aliceToken));
            }

            // Should be blocked now
            mockMvc.perform(get("/api/v1/messages/conversation/any")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isTooManyRequests());

            // Reset and try again
            rateLimiterService.reset("127.0.0.1", RateLimiterService.LimitType.API);

            mockMvc.perform(get("/api/v1/messages/conversation/any")
                            .header("Authorization", aliceToken))
                    .andExpect(result ->
                            assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
        }
    }
}
