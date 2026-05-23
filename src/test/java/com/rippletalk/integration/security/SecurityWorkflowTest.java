package com.rippletalk.integration.security;

import com.rippletalk.model.User;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Security workflow — JWT filter and endpoint protection")
class SecurityWorkflowTest extends BaseIntegrationTest {

    private User   alice;
    private String validToken;

    @Override
    protected void extraSetup() {
        alice      = persistUser("alice", "alice@example.com");
        validToken = bearerToken(alice);
    }


    @Nested
    @DisplayName("Public endpoints — accessible without authentication")
    class PublicEndpoints {

        @Test
        @DisplayName("/api/v1/auth/login is reachable without token")
        void loginIsPublic() throws Exception {
            // No auth header — should not get 401 (will get 400/401 for missing body, not 403)
            mockMvc.perform(post("/api/v1/auth/login"))
                    .andExpect(result ->
                            org.assertj.core.api.Assertions.assertThat(
                                    result.getResponse().getStatus()).isNotEqualTo(403));
        }

        @Test
        @DisplayName("/api/v1/auth/register is reachable without token")
        void registerIsPublic() throws Exception {
            mockMvc.perform(post("/api/v1/auth/register"))
                    .andExpect(result ->
                            org.assertj.core.api.Assertions.assertThat(
                                    result.getResponse().getStatus()).isNotEqualTo(403));
        }

        @Test
        @DisplayName("/actuator/health is reachable without token")
        void healthIsPublic() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk());
        }
    }


    @Nested
    @DisplayName("Protected endpoints — require valid JWT")
    class ProtectedEndpoints {

        @Test
        @DisplayName("GET /api/messages/conversation/{id} — 401 without token")
        void messages401WithoutToken() throws Exception {
            mockMvc.perform(get("/api/v1/messages/conversation/some-id"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("GET /api/groups/{id} — 401 without token")
        void groups401WithoutToken() throws Exception {
            mockMvc.perform(get("/api/v1/groups/some-id"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("POST /api/groups — 401 without token")
        void createGroup401WithoutToken() throws Exception {
            mockMvc.perform(post("/api/v1/groups"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("POST /api/auth/logout — 401 without token")
        void logout401WithoutToken() throws Exception {
            mockMvc.perform(post("/api/v1/auth/logout"))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("Malformed / expired tokens")
    class InvalidTokens {

        @Test
        @DisplayName("401 — random string as Bearer token")
        void randomString() throws Exception {
            mockMvc.perform(get("/api/v1/groups/x")
                            .header("Authorization", "Bearer not.a.real.token"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("401 — tampered token signature")
        void tamperedSignature() throws Exception {
            String token = jwtService.generateAccessToken(alice);
            String tampered = token.substring(0, token.length() - 6) + "XXXXXX";
            mockMvc.perform(get("/api/v1/groups/x")
                            .header("Authorization", "Bearer " + tampered))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("401 — expired access token")
        void expiredToken() throws Exception {
            // Issue a token that is already expired
            ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", -1L);
            String expiredToken = "Bearer " + jwtService.generateAccessToken(alice);
            // Restore normal expiry for other tests
            ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", 900_000L);

            mockMvc.perform(get("/api/v1/groups/x")
                            .header("Authorization", expiredToken))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("401 — using a refresh token as an access token is rejected")
        void refreshTokenAsAccessToken() throws Exception {
            String refreshToken = "Bearer " + jwtService.generateRefreshToken(alice);

            mockMvc.perform(get("/api/v1/groups/x")
                            .header("Authorization", refreshToken))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("401 — missing Bearer prefix")
        void missingBearerPrefix() throws Exception {
            String token = jwtService.generateAccessToken(alice);
            mockMvc.perform(get("/api/v1/groups/x")
                            .header("Authorization", token)) // no "Bearer " prefix
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("Valid token — grants access to protected resources")
    class ValidToken {

        @Test
        @DisplayName("200 — valid JWT allows access to message history")
        void validTokenGrantsAccess() throws Exception {
            User bob = persistUser("bob", "bob@example.com");

            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", validToken))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("200 — valid JWT allows group creation")
        void validTokenAllowsGroupCreation() throws Exception {
            mockMvc.perform(post("/api/v1/groups")
                            .header("Authorization", validToken)
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                            .content(json(com.rippletalk.dto.request.CreateGroupRequest.builder()
                                    .name("Auth Test Group").build())))
                    .andExpect(status().isCreated());
        }
    }
}
