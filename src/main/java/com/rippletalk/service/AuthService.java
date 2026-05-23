package com.rippletalk.service;

import com.rippletalk.dto.request.LoginRequest;
import com.rippletalk.dto.request.RegisterRequest;
import com.rippletalk.dto.response.AuthResponse;
import com.rippletalk.exception.NotFoundException;
import com.rippletalk.model.RefreshToken;
import com.rippletalk.model.User;
import com.rippletalk.repository.RefreshTokenRepository;
import com.rippletalk.repository.UserRepository;
import com.rippletalk.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository         userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService             jwtService;
    private final PasswordEncoder        passwordEncoder;
    private final AuthenticationManager  authenticationManager;


    @Transactional
    public AuthResponse register(RegisterRequest req) {
        if (userRepository.existsByEmail(req.getEmail()))
            throw new IllegalArgumentException("Email is already registered");
        if (userRepository.existsByUsername(req.getUsername()))
            throw new IllegalArgumentException("Username is already taken");

        User user = User.builder()
                .username(req.getUsername())
                .email(req.getEmail())
                .phoneNumber(req.getPhoneNumber())
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .displayName(req.getDisplayName() != null ? req.getDisplayName() : req.getUsername())
                .build();

        userRepository.save(user);
        log.info("New user registered: {}", user.getUsername());
        return issueTokenPair(user, null, null);
    }


    @Transactional
    public AuthResponse login(LoginRequest req, HttpServletRequest http) {
        User user = userRepository.findByEmailOrUsername(req.getIdentifier())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (user.isLocked())
            throw new LockedException("Account is temporarily locked. Try again later.");

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(user.getUsername(), req.getPassword()));
        } catch (BadCredentialsException ex) {
            user.incrementFailedAttempts();
            userRepository.save(user);
            log.warn("Failed login attempt for: {}", req.getIdentifier());
            throw ex;
        }

        user.resetFailedAttempts();
        user.setStatus(User.UserStatus.ONLINE);
        user.setLastSeen(Instant.now());
        userRepository.save(user);

        return issueTokenPair(user, http.getHeader("User-Agent"), resolveIp(http));
    }


    @Transactional
    public AuthResponse refreshToken(String rawToken) {
        RefreshToken rt = refreshTokenRepository.findByToken(rawToken)
                .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token"));

        if (rt.isRevoked())
            throw new IllegalArgumentException("Refresh token has been revoked");
        if (rt.isExpired()) {
            refreshTokenRepository.delete(rt);
            throw new IllegalArgumentException("Refresh token has expired");
        }

        rt.setRevoked(true);
        refreshTokenRepository.save(rt);
        return issueTokenPair(rt.getUser(), rt.getDeviceInfo(), rt.getIpAddress());
    }


    @Transactional
    public void logout(String rawToken, String username) {
        refreshTokenRepository.findByToken(rawToken).ifPresent(rt -> {
            rt.setRevoked(true);
            refreshTokenRepository.save(rt);
        });
        userRepository.findByUsername(username).ifPresent(u -> {
            u.setStatus(User.UserStatus.OFFLINE);
            u.setLastSeen(Instant.now());
            userRepository.save(u);
        });
    }

    @Transactional
    public void logoutAllDevices(String username) {
        userRepository.findByUsername(username).ifPresent(u -> {
            refreshTokenRepository.revokeAllByUserId(u.getId());
            u.setStatus(User.UserStatus.OFFLINE);
            u.setLastSeen(Instant.now());
            userRepository.save(u);
        });
    }


    private AuthResponse issueTokenPair(User user, String deviceInfo, String ipAddress) {
        String accessToken  = jwtService.generateAccessToken(user);
        String refreshValue = UUID.randomUUID().toString();

        refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .token(refreshValue)
                .expiresAt(Instant.now().plusMillis(604_800_000L))
                .createdAt(Instant.now())
                .deviceInfo(deviceInfo)
                .ipAddress(ipAddress)
                .build());

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshValue)
                .tokenType("Bearer")
                .expiresIn(900L)
                .userId(user.getId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .build();
    }

    private String resolveIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        return (xff != null && !xff.isBlank()) ? xff.split(",")[0].trim() : req.getRemoteAddr();
    }
}
