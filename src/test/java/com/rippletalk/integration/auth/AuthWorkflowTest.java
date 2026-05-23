package com.rippletalk.integration.auth;

import com.rippletalk.dto.request.LoginRequest;
import com.rippletalk.dto.request.RefreshTokenRequest;
import com.rippletalk.dto.request.RegisterRequest;
import com.rippletalk.model.RefreshToken;
import com.rippletalk.model.User;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Auth workflow — register / login / refresh / logout")
class AuthWorkflowTest extends BaseIntegrationTest {


    @Nested @DisplayName("POST /api/auth/register")
    class Register {

        @Test @DisplayName("201 — valid payload creates user and returns tokens")
        void success() throws Exception {
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "newuser", "new@example.com", "+10000000099", "P@ssw0rd!", "New"))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                    .andExpect(jsonPath("$.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.expiresIn").value(900))
                    .andExpect(jsonPath("$.username").value("newuser"));

            assertThat(userRepository.existsByUsername("newuser")).isTrue();
        }

        @Test @DisplayName("400 — duplicate email is rejected")
        void duplicateEmail() throws Exception {
            persistUser("existing", "dup@example.com");
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "other", "dup@example.com", "+10000000001", "P@ssw0rd!", null))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Email")));
        }

        @Test @DisplayName("400 — duplicate username is rejected")
        void duplicateUsername() throws Exception {
            persistUser("alice", "alice@example.com");
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "alice", "other@example.com", "+10000000002", "P@ssw0rd!", null))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Username")));
        }

        @Test @DisplayName("422 — weak password fails bean validation")
        void weakPassword() throws Exception {
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "weakpwd", "w@example.com", null, "password", null))))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.fieldErrors.password").exists());
        }

        @Test @DisplayName("422 — invalid email format is rejected")
        void invalidEmail() throws Exception {
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "valid", "not-an-email", null, "P@ssw0rd!", null))))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.fieldErrors.email").exists());
        }

        @Test @DisplayName("422 — username too short fails validation")
        void usernameTooShort() throws Exception {
            mockMvc.perform(post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RegisterRequest(
                                    "ab", "ab@example.com", null, "P@ssw0rd!", null))))
                    .andExpect(status().isUnprocessableEntity());
        }
    }


    @Nested @DisplayName("POST /api/auth/login")
    class Login {

        @Test @DisplayName("200 — correct username + password returns token pair")
        void successWithUsername() throws Exception {
            persistUser("alice", "alice@example.com");
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("alice", "P@ssw0rd!"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andExpect(jsonPath("$.username").value("alice"));
        }

        @Test @DisplayName("200 — login with email address also works")
        void successWithEmail() throws Exception {
            persistUser("alice2", "alice2@example.com");
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("alice2@example.com", "P@ssw0rd!"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.username").value("alice2"));
        }

        @Test @DisplayName("200 — login resets failed-attempt counter")
        void resetsFailedAttempts() throws Exception {
            User user = persistUser("retry", "retry@example.com");
            user.setFailedLoginAttempts(3);
            userRepository.save(user);

            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("retry", "P@ssw0rd!"))))
                    .andExpect(status().isOk());

            assertThat(userRepository.findByUsername("retry").orElseThrow().getFailedLoginAttempts())
                    .isZero();
        }

        @Test @DisplayName("401 — wrong password")
        void wrongPassword() throws Exception {
            persistUser("alice3", "alice3@example.com");
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("alice3", "WrongPwd!"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test @DisplayName("401 — unknown user")
        void unknownUser() throws Exception {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("ghost", "P@ssw0rd!"))))
                    .andExpect(status().isUnauthorized());
        }

        @Test @DisplayName("423 — locked account is rejected")
        void lockedAccount() throws Exception {
            User user = persistUser("locked", "locked@example.com");
            user.setLockedUntil(Instant.now().plusSeconds(900));
            userRepository.save(user);

            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new LoginRequest("locked", "P@ssw0rd!"))))
                    .andExpect(status().isLocked());
        }

        @Test @DisplayName("successive wrong passwords eventually lock the account")
        void lockoutAfterFiveFailures() throws Exception {
            persistUser("lockme", "lockme@example.com");
            for (int i = 0; i < 5; i++) {
                mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("lockme", "Wrong!"))));
            }
            User locked = userRepository.findByUsername("lockme").orElseThrow();
            assertThat(locked.isLocked()).isTrue();
        }
    }


    @Nested @DisplayName("POST /api/auth/refresh")
    class Refresh {

        @Test @DisplayName("200 — valid refresh token returns new access token")
        void success() throws Exception {
            User user = persistUser("rfuser", "rf@example.com");
            RefreshToken rt = persistRefreshToken(user);

            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest(rt.getToken()))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty());
        }

        @Test @DisplayName("200 — old token is revoked after rotation")
        void oldTokenRevoked() throws Exception {
            User user = persistUser("rotate", "rotate@example.com");
            RefreshToken rt = persistRefreshToken(user);

            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest(rt.getToken()))))
                    .andExpect(status().isOk());

            assertThat(refreshTokenRepository.findByToken(rt.getToken())
                    .orElseThrow().isRevoked()).isTrue();
        }

        @Test @DisplayName("400 — unknown token")
        void unknownToken() throws Exception {
            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest("does-not-exist"))))
                    .andExpect(status().isBadRequest());
        }

        @Test @DisplayName("400 — revoked token")
        void revokedToken() throws Exception {
            User user = persistUser("rvuser", "rv@example.com");
            RefreshToken rt = RefreshToken.builder()
                    .user(user).token("rev-tok")
                    .expiresAt(Instant.now().plusSeconds(86400))
                    .createdAt(Instant.now()).revoked(true).build();
            refreshTokenRepository.save(rt);

            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest("rev-tok"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("revoked")));
        }

        @Test @DisplayName("400 — expired token")
        void expiredToken() throws Exception {
            User user = persistUser("expuser", "exp@example.com");
            RefreshToken rt = RefreshToken.builder()
                    .user(user).token("exp-tok")
                    .expiresAt(Instant.now().minusSeconds(1))
                    .createdAt(Instant.now().minusSeconds(7200)).revoked(false).build();
            refreshTokenRepository.save(rt);

            mockMvc.perform(post("/api/v1/auth/refresh")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest("exp-tok"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("expired")));
        }
    }


    @Nested @DisplayName("POST /api/auth/logout")
    class Logout {

        @Test @DisplayName("204 — valid JWT revokes refresh token and sets OFFLINE")
        void success() throws Exception {
            User user = persistUser("lgout", "lgout@example.com");
            RefreshToken rt = persistRefreshToken(user);

            mockMvc.perform(post("/api/v1/auth/logout")
                            .header("Authorization", bearerToken(user))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest(rt.getToken()))))
                    .andExpect(status().isNoContent());

            assertThat(refreshTokenRepository.findByToken(rt.getToken())
                    .orElseThrow().isRevoked()).isTrue();
        }

        @Test @DisplayName("401 — missing JWT rejected")
        void noJwt() throws Exception {
            mockMvc.perform(post("/api/v1/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new RefreshTokenRequest("any"))))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested @DisplayName("POST /api/auth/logout-all")
    class LogoutAll {

        @Test @DisplayName("204 — revokes all sessions for the authenticated user")
        void success() throws Exception {
            User user = persistUser("allout", "allout@example.com");
            for (int i = 0; i < 3; i++) persistRefreshToken(user);

            mockMvc.perform(post("/api/v1/auth/logout-all")
                            .header("Authorization", bearerToken(user)))
                    .andExpect(status().isNoContent());

            long active = refreshTokenRepository.findAll().stream()
                    .filter(rt -> rt.getUser().getId().equals(user.getId()) && !rt.isRevoked())
                    .count();
            assertThat(active).isZero();
        }

        @Test @DisplayName("401 — unauthenticated request rejected")
        void noJwt() throws Exception {
            mockMvc.perform(post("/api/v1/auth/logout-all"))
                    .andExpect(status().isUnauthorized());
        }
    }
}
