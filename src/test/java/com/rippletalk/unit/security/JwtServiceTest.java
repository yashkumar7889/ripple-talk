package com.rippletalk.unit.security;

import com.rippletalk.model.User;
import com.rippletalk.security.JwtService;
import com.rippletalk.testutil.TestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("JwtService — token generation and validation")
class JwtServiceTest {

    private static final String SECRET =
            "5a7134743777217a25432a462d4a614e645267556b58703273357638792f423f";

    private JwtService jwtService;
    private User       alice;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secretKey",              SECRET);
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration",  900_000L);
        ReflectionTestUtils.setField(jwtService, "refreshTokenExpiration", 604_800_000L);
        alice = TestDataFactory.alice();
    }


    @Nested @DisplayName("generateAccessToken()")
    class GenerateAccess {

        @Test @DisplayName("returns non-blank JWT")
        void nonBlank() {
            assertThat(jwtService.generateAccessToken(alice)).isNotBlank();
        }

        @Test @DisplayName("subject is the username")
        void subjectIsUsername() {
            String token = jwtService.generateAccessToken(alice);
            assertThat(jwtService.extractUsername(token)).isEqualTo("alice");
        }

        @Test @DisplayName("userId claim matches user id")
        void userIdClaim() {
            String token = jwtService.generateAccessToken(alice);
            assertThat(jwtService.extractUserId(token)).isEqualTo(alice.getId());
        }

        @Test @DisplayName("type claim is 'access'")
        void typeIsAccess() {
            assertThat(jwtService.isAccessToken(jwtService.generateAccessToken(alice))).isTrue();
        }

        @Test @DisplayName("expiry is ~15 minutes from now")
        void expiry15Min() {
            long before = System.currentTimeMillis();
            Date exp = jwtService.extractExpiration(jwtService.generateAccessToken(alice));
            assertThat(exp.getTime() - before).isBetween(898_000L, 902_000L);
        }

        @Test @DisplayName("consecutive tokens have unique jti")
        void uniqueTokens() {
            assertThat(jwtService.generateAccessToken(alice))
                    .isNotEqualTo(jwtService.generateAccessToken(alice));
        }
    }


    @Nested @DisplayName("generateRefreshToken()")
    class GenerateRefresh {

        @Test @DisplayName("type claim is NOT 'access'")
        void typeIsNotAccess() {
            assertThat(jwtService.isAccessToken(jwtService.generateRefreshToken(alice))).isFalse();
        }

        @Test @DisplayName("expiry is ~7 days from now")
        void expiry7Days() {
            long before = System.currentTimeMillis();
            Date exp = jwtService.extractExpiration(jwtService.generateRefreshToken(alice));
            assertThat(exp.getTime() - before).isBetween(604_798_000L, 604_802_000L);
        }
    }


    @Nested @DisplayName("isTokenValid()")
    class Validate {

        @Test @DisplayName("true for a fresh token with correct username")
        void validFreshToken() {
            String t = jwtService.generateAccessToken(alice);
            assertThat(jwtService.isTokenValid(t, "alice")).isTrue();
        }

        @Test @DisplayName("false when username does not match")
        void wrongUsername() {
            String t = jwtService.generateAccessToken(alice);
            assertThat(jwtService.isTokenValid(t, "mallory")).isFalse();
        }

        @Test @DisplayName("false for an already-expired token")
        void expiredToken() {
            ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", -1L);
            String t = jwtService.generateAccessToken(alice);
            assertThat(jwtService.isTokenValid(t, "alice")).isFalse();
        }

        @Test @DisplayName("false for a tampered signature")
        void tamperedToken() {
            String t = jwtService.generateAccessToken(alice);
            String tampered = t.substring(0, t.length() - 6) + "XXXXXX";
            assertThat(jwtService.isTokenValid(tampered, "alice")).isFalse();
        }

        @Test @DisplayName("false for a random string")
        void garbage() {
            assertThat(jwtService.isTokenValid("not.a.jwt", "alice")).isFalse();
        }
    }
}
