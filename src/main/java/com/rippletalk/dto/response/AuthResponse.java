package com.rippletalk.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

@Schema(description = "Token pair and user info returned after successful authentication")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class AuthResponse {

    @Schema(description = "JWT access token — include as `Authorization: Bearer <token>` on subsequent requests",
            example = "eyJhbGciOiJIUzI1NiJ9...")
    private String accessToken;

    @Schema(description = "Opaque refresh token — use with POST /api/auth/refresh to get a new access token",
            example = "550e8400-e29b-41d4-a716-446655440000")
    private String refreshToken;

    @Schema(description = "Token type — always 'Bearer'", example = "Bearer")
    private String tokenType;

    @Schema(description = "Access token lifetime in seconds", example = "900")
    private long expiresIn;

    @Schema(description = "UUID of the authenticated user",
            example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String userId;

    @Schema(description = "Username of the authenticated user", example = "alice_smith")
    private String username;

    @Schema(description = "Display name of the authenticated user", example = "Alice Smith")
    private String displayName;
}
