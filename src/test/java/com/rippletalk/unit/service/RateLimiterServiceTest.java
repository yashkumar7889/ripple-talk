package com.rippletalk.unit.service;

import com.rippletalk.service.RateLimiterService;
import com.rippletalk.service.RateLimiterService.LimitType;
import io.github.bucket4j.ConsumptionProbe;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RateLimiterService — token bucket behaviour")
class RateLimiterServiceTest {

    private RateLimiterService svc;

    @BeforeEach
    void setUp() {
        svc = new RateLimiterService();
        // Small capacities so tests can exhaust buckets quickly
        ReflectionTestUtils.setField(svc, "authCapacity",         3);
        ReflectionTestUtils.setField(svc, "authRefillSeconds",    60);
        ReflectionTestUtils.setField(svc, "messageCapacity",      5);
        ReflectionTestUtils.setField(svc, "messageRefillSeconds", 60);
        ReflectionTestUtils.setField(svc, "apiCapacity",          10);
        ReflectionTestUtils.setField(svc, "apiRefillSeconds",     60);
    }


    @Nested @DisplayName("tryConsume()")
    class TryConsume {

        @Test @DisplayName("first call succeeds and returns remaining = capacity-1")
        void firstCallSucceeds() {
            ConsumptionProbe p = svc.tryConsume("ip-1", LimitType.AUTH);
            assertThat(p.isConsumed()).isTrue();
            assertThat(p.getRemainingTokens()).isEqualTo(2);
        }

        @Test @DisplayName("blocked after capacity is exhausted")
        void blockedAfterExhaustion() {
            for (int i = 0; i < 3; i++) svc.tryConsume("ip-2", LimitType.AUTH);
            ConsumptionProbe p = svc.tryConsume("ip-2", LimitType.AUTH);
            assertThat(p.isConsumed()).isFalse();
            assertThat(p.getRemainingTokens()).isZero();
        }

        @Test @DisplayName("different keys have independent buckets")
        void independentBuckets() {
            for (int i = 0; i < 3; i++) svc.tryConsume("ip-A", LimitType.AUTH);
            assertThat(svc.tryConsume("ip-B", LimitType.AUTH).isConsumed()).isTrue();
        }

        @Test @DisplayName("same key, different limit types are independent")
        void differentTypesIndependent() {
            for (int i = 0; i < 3; i++) svc.tryConsume("user-X", LimitType.AUTH);
            assertThat(svc.tryConsume("user-X", LimitType.MESSAGE).isConsumed()).isTrue();
        }
    }


    @Nested @DisplayName("isRateLimited()")
    class IsRateLimited {

        @Test @DisplayName("false while tokens available")
        void falseWhileAvailable() {
            assertThat(svc.isRateLimited("ip-3", LimitType.API)).isFalse();
        }

        @Test @DisplayName("true after exhaustion")
        void trueAfterExhaustion() {
            for (int i = 0; i < 3; i++) svc.tryConsume("ip-4", LimitType.AUTH);
            assertThat(svc.isRateLimited("ip-4", LimitType.AUTH)).isTrue();
        }
    }


    @Test @DisplayName("remainingTokens equals full capacity for fresh key")
    void remainingFullForFreshKey() {
        assertThat(svc.remainingTokens("fresh", LimitType.MESSAGE)).isEqualTo(5);
    }

    @Test @DisplayName("remainingTokens decreases by 1 per consume")
    void remainingDecreases() {
        svc.tryConsume("dec", LimitType.MESSAGE);
        assertThat(svc.remainingTokens("dec", LimitType.MESSAGE)).isEqualTo(4);
    }


    @Test @DisplayName("reset restores full capacity after exhaustion")
    void resetRestoresCapacity() {
        for (int i = 0; i < 3; i++) svc.tryConsume("ip-5", LimitType.AUTH);
        assertThat(svc.isRateLimited("ip-5", LimitType.AUTH)).isTrue();

        svc.reset("ip-5", LimitType.AUTH);
        assertThat(svc.isRateLimited("ip-5", LimitType.AUTH)).isFalse();
    }


    @Test @DisplayName("MESSAGE tier allows exactly 5 calls before blocking")
    void messageTier() {
        for (int i = 0; i < 5; i++)
            assertThat(svc.tryConsume("msg", LimitType.MESSAGE).isConsumed()).isTrue();
        assertThat(svc.tryConsume("msg", LimitType.MESSAGE).isConsumed()).isFalse();
    }

    @Test @DisplayName("API tier allows exactly 10 calls before blocking")
    void apiTier() {
        for (int i = 0; i < 10; i++)
            assertThat(svc.tryConsume("api", LimitType.API).isConsumed()).isTrue();
        assertThat(svc.tryConsume("api", LimitType.API).isConsumed()).isFalse();
    }
}
