package com.rippletalk.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Schema(description = "Credentials for authenticating an existing user")
@Data @NoArgsConstructor @AllArgsConstructor
public class LoginRequest {

    @Schema(description = "The user's username OR email address",
            example = "alice_smith", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Email or username is required")
    private String identifier;

    @Schema(description = "Account password",
            example = "Str0ng@Pass!", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Password is required")
    private String password;
}
