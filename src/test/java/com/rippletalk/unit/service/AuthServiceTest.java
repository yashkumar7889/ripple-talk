package com.rippletalk.unit.service;

import com.rippletalk.dto.request.LoginRequest;
import com.rippletalk.dto.request.RegisterRequest;
import com.rippletalk.dto.response.AuthResponse;
import com.rippletalk.model.RefreshToken;
import com.rippletalk.model.User;
import com.rippletalk.repository.RefreshTokenRepository;
import com.rippletalk.repository.UserRepository;
import com.rippletalk.security.JwtService;
import com.rippletalk.service.AuthService;
import com.rippletalk.testutil.TestDataFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthService — register / login / refresh / logout")
class AuthServiceTest {

    @Mock private UserRepository         userRepo;
    @Mock private RefreshTokenRepository rtRepo;
    @Mock private JwtService             jwtService;
    @Mock private PasswordEncoder        encoder;
    @Mock private AuthenticationManager  authManager;
    @Mock private HttpServletRequest     httpReq;

    @InjectMocks private AuthService authService;

    @Captor private ArgumentCaptor<User>         userCaptor;
    @Captor private ArgumentCaptor<RefreshToken> rtCaptor;

    @BeforeEach
    void httpStubs() {
        lenient().when(httpReq.getHeader("User-Agent")).thenReturn("JUnit/5");
        lenient().when(httpReq.getHeader("X-Forwarded-For")).thenReturn(null);
        lenient().when(httpReq.getRemoteAddr()).thenReturn("127.0.0.1");
    }


    @Nested @DisplayName("register()")
    class Register {

        private final RegisterRequest req = new RegisterRequest(
                "alice", "alice@example.com", "+10001112222", "P@ssw0rd!", "Alice");

        @Test @DisplayName("persists user with hashed password and returns token pair")
        void persistsAndReturnsTokens() {
            when(userRepo.existsByEmail(req.getEmail())).thenReturn(false);
            when(userRepo.existsByUsername(req.getUsername())).thenReturn(false);
            when(encoder.encode(req.getPassword())).thenReturn("$hashed$");
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(jwtService.generateAccessToken(any())).thenReturn("access-tok");
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            AuthResponse resp = authService.register(req);

            assertThat(resp.getAccessToken()).isEqualTo("access-tok");
            assertThat(resp.getRefreshToken()).isNotBlank();
            assertThat(resp.getTokenType()).isEqualTo("Bearer");
            assertThat(resp.getExpiresIn()).isEqualTo(900L);

            verify(userRepo).save(userCaptor.capture());
            assertThat(userCaptor.getValue().getPasswordHash()).isEqualTo("$hashed$");
        }

        @Test @DisplayName("uses username as displayName when displayName is null")
        void usernameAsDisplayName() {
            req.setDisplayName(null);
            when(userRepo.existsByEmail(any())).thenReturn(false);
            when(userRepo.existsByUsername(any())).thenReturn(false);
            when(encoder.encode(any())).thenReturn("$h");
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(jwtService.generateAccessToken(any())).thenReturn("t");
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            authService.register(req);
            verify(userRepo).save(userCaptor.capture());
            assertThat(userCaptor.getValue().getDisplayName()).isEqualTo("alice");
        }

        @Test @DisplayName("throws when email already exists")
        void duplicateEmail() {
            when(userRepo.existsByEmail(req.getEmail())).thenReturn(true);
            assertThatThrownBy(() -> authService.register(req))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Email");
        }

        @Test @DisplayName("throws when username already exists")
        void duplicateUsername() {
            when(userRepo.existsByEmail(any())).thenReturn(false);
            when(userRepo.existsByUsername(req.getUsername())).thenReturn(true);
            assertThatThrownBy(() -> authService.register(req))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Username");
        }
    }


    @Nested @DisplayName("login()")
    class Login {

        private User alice;

        @BeforeEach
        void setUp() { alice = TestDataFactory.alice(); }

        @Test @DisplayName("successful login returns tokens and sets user ONLINE")
        void success() {
            when(userRepo.findByEmailOrUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(jwtService.generateAccessToken(any())).thenReturn("access");
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            AuthResponse resp = authService.login(new LoginRequest("alice", "P@ssw0rd!"), httpReq);

            assertThat(resp.getUsername()).isEqualTo("alice");
            verify(userRepo).save(userCaptor.capture());
            assertThat(userCaptor.getValue().getStatus()).isEqualTo(User.UserStatus.ONLINE);
            assertThat(userCaptor.getValue().getFailedLoginAttempts()).isZero();
        }

        @Test @DisplayName("throws BadCredentialsException for unknown user")
        void unknownUser() {
            when(userRepo.findByEmailOrUsername("ghost")).thenReturn(Optional.empty());
            assertThatThrownBy(() -> authService.login(new LoginRequest("ghost", "x"), httpReq))
                    .isInstanceOf(BadCredentialsException.class);
        }

        @Test @DisplayName("throws LockedException for locked account")
        void lockedAccount() {
            alice.setLockedUntil(Instant.now().plusSeconds(900));
            when(userRepo.findByEmailOrUsername("alice")).thenReturn(Optional.of(alice));
            assertThatThrownBy(() -> authService.login(new LoginRequest("alice", "x"), httpReq))
                    .isInstanceOf(LockedException.class);
        }

        @Test @DisplayName("increments failedAttempts and re-throws on wrong password")
        void incrementsOnBadPassword() {
            when(userRepo.findByEmailOrUsername("alice")).thenReturn(Optional.of(alice));
            doThrow(new BadCredentialsException("bad")).when(authManager).authenticate(any());
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            assertThatThrownBy(() -> authService.login(new LoginRequest("alice", "wrong"), httpReq))
                    .isInstanceOf(BadCredentialsException.class);

            verify(userRepo).save(userCaptor.capture());
            assertThat(userCaptor.getValue().getFailedLoginAttempts()).isEqualTo(1);
        }

        @Test @DisplayName("uses X-Forwarded-For for IP when present")
        void usesForwardedIp() {
            when(httpReq.getHeader("X-Forwarded-For")).thenReturn("10.0.0.1, 192.168.1.1");
            when(userRepo.findByEmailOrUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(jwtService.generateAccessToken(any())).thenReturn("tok");
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            authService.login(new LoginRequest("alice", "P@ssw0rd!"), httpReq);

            verify(rtRepo).save(rtCaptor.capture());
            assertThat(rtCaptor.getValue().getIpAddress()).isEqualTo("10.0.0.1");
        }
    }


    @Nested @DisplayName("refreshToken()")
    class Refresh {

        @Test @DisplayName("valid token issues new pair and revokes old token")
        void validToken() {
            User alice = TestDataFactory.alice();
            RefreshToken rt = TestDataFactory.validRefreshToken(alice);

            when(rtRepo.findByToken(rt.getToken())).thenReturn(Optional.of(rt));
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(jwtService.generateAccessToken(any())).thenReturn("new-access");

            AuthResponse resp = authService.refreshToken(rt.getToken());

            assertThat(resp.getAccessToken()).isEqualTo("new-access");
            assertThat(rt.isRevoked()).isTrue();
        }

        @Test @DisplayName("throws for unknown token")
        void unknownToken() {
            when(rtRepo.findByToken("bad")).thenReturn(Optional.empty());
            assertThatThrownBy(() -> authService.refreshToken("bad"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid");
        }

        @Test @DisplayName("throws for already-revoked token")
        void revokedToken() {
            User alice = TestDataFactory.alice();
            RefreshToken rt = TestDataFactory.revokedRefreshToken(alice);
            when(rtRepo.findByToken(rt.getToken())).thenReturn(Optional.of(rt));
            assertThatThrownBy(() -> authService.refreshToken(rt.getToken()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("revoked");
        }

        @Test @DisplayName("throws for expired token and deletes it")
        void expiredToken() {
            User alice = TestDataFactory.alice();
            RefreshToken rt = TestDataFactory.expiredRefreshToken(alice);
            when(rtRepo.findByToken(rt.getToken())).thenReturn(Optional.of(rt));
            assertThatThrownBy(() -> authService.refreshToken(rt.getToken()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("expired");
            verify(rtRepo).delete(rt);
        }
    }


    @Nested @DisplayName("logout()")
    class Logout {

        @Test @DisplayName("revokes token and sets user status OFFLINE")
        void revokesAndSetsOffline() {
            User alice = TestDataFactory.alice();
            alice.setStatus(User.UserStatus.ONLINE);
            RefreshToken rt = TestDataFactory.validRefreshToken(alice);

            when(rtRepo.findByToken(rt.getToken())).thenReturn(Optional.of(rt));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(rtRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            authService.logout(rt.getToken(), "alice");

            assertThat(rt.isRevoked()).isTrue();
            verify(userRepo).save(userCaptor.capture());
            assertThat(userCaptor.getValue().getStatus()).isEqualTo(User.UserStatus.OFFLINE);
        }
    }


    @Nested @DisplayName("logoutAllDevices()")
    class LogoutAll {

        @Test @DisplayName("calls revokeAllByUserId for the user")
        void revokesAll() {
            User alice = TestDataFactory.alice();
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            authService.logoutAllDevices("alice");

            verify(rtRepo).revokeAllByUserId(alice.getId());
        }
    }
}
