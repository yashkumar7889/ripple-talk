package com.rippletalk.controller;

import com.rippletalk.config.ApiVersionConstants;
import com.rippletalk.dto.request.LoginRequest;
import com.rippletalk.dto.request.RefreshTokenRequest;
import com.rippletalk.dto.request.RegisterRequest;
import com.rippletalk.dto.response.AuthResponse;
import com.rippletalk.exception.ErrorResponse;
import com.rippletalk.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@Tag(
    name        = "Authentication",
    description = "Public endpoints for account registration, login, token refresh, and logout. " +
                  "Base path: " + ApiVersionConstants.V1_AUTH
)
@RestController
@RequestMapping(ApiVersionConstants.V1_AUTH)
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(
        summary     = "Register a new user account",
        description = """
            Creates a new user account and immediately returns a JWT access token (15 min)
            and a refresh token (7 days). No login call needed afterwards.

            **Password rules:** min 8 chars, at least one digit, uppercase, lowercase,
            and special character (`@#$%^&+=!`).
            """
    )
    @ApiResponses({
        @ApiResponse(
            responseCode = "201", description = "Account created — token pair returned",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = AuthResponse.class),
                examples = @ExampleObject(name = "success", value = """
                    {
                      "accessToken":  "eyJhbGciOiJIUzI1NiJ9...",
                      "refreshToken": "550e8400-e29b-41d4-a716-446655440000",
                      "tokenType":    "Bearer",
                      "expiresIn":    900,
                      "userId":       "a1b2c3d4-...",
                      "username":     "alice",
                      "displayName":  "Alice"
                    }
                    """))),
        @ApiResponse(responseCode = "400",
            description = "Email or username already registered",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "422",
            description = "Validation failed (weak password, invalid email, etc.)",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @Operation(
        summary     = "Login with username or email",
        description = """
            Authenticates the user and returns a JWT access token (**15 min**) and a
            refresh token (**7 days**). The `identifier` field accepts either username or email.

            **Account lockout:** 5 consecutive failures → 15-minute lockout.
            """
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Login successful",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = AuthResponse.class))),
        @ApiResponse(responseCode = "401", description = "Invalid credentials",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Invalid credentials\"}"))),
        @ApiResponse(responseCode = "423", description = "Account temporarily locked",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/login")
    public AuthResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        return authService.login(request, httpRequest);
    }

    @Operation(
        summary     = "Refresh access token",
        description = """
            Exchanges a valid refresh token for a **new access token + new refresh token**
            (rotation — old token is immediately revoked). Call this before the access
            token expires to keep sessions alive without re-login.
            """
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "New token pair issued",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = AuthResponse.class))),
        @ApiResponse(responseCode = "400",
            description = "Token not found, revoked, or expired",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refreshToken(request.getRefreshToken());
    }

    @Operation(
        summary     = "Logout current device",
        description = "Revokes the supplied refresh token and sets the user's presence to **OFFLINE**.",
        security    = @SecurityRequirement(name = "BearerAuth")
    )
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Logged out successfully"),
        @ApiResponse(responseCode = "401", description = "Missing or invalid access token",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(
            @Valid @RequestBody RefreshTokenRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        authService.logout(request.getRefreshToken(), userDetails.getUsername());
    }

    @Operation(
        summary     = "Logout from all devices",
        description = "Revokes **all** refresh tokens for the authenticated user.",
        security    = @SecurityRequirement(name = "BearerAuth")
    )
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "All sessions revoked"),
        @ApiResponse(responseCode = "401", description = "Missing or invalid access token",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal UserDetails userDetails) {
        authService.logoutAllDevices(userDetails.getUsername());
    }
}
