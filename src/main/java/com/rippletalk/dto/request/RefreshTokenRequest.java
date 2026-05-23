package com.rippletalk.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Schema(description = "Payload containing the refresh token to exchange or revoke")
@Data @NoArgsConstructor @AllArgsConstructor
public class RefreshTokenRequest {

    @Schema(description = "Opaque refresh token received from login or a previous refresh call",
            example = "550e8400-e29b-41d4-a716-446655440000",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Refresh token is required")
    private String refreshToken;
}
