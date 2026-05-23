package com.rippletalk.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.*;

@Schema(description = "Payload required to create a new user account")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class RegisterRequest {

    @Schema(description = "Unique username (letters, digits, underscores only)",
            example = "alice_smith", minLength = 3, maxLength = 50, requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be 3–50 characters")
    @Pattern(regexp = "^[a-zA-Z0-9_]+$",
             message = "Username may only contain letters, numbers and underscores")
    private String username;

    @Schema(description = "Valid email address", example = "alice@example.com",
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Email is required")
    @Email(message = "Must be a valid email address")
    private String email;

    @Schema(description = "Phone number including country code (optional)",
            example = "+12025551234", minLength = 10, maxLength = 20)
    @Size(min = 10, max = 20, message = "Phone number must be 10–20 characters")
    private String phoneNumber;

    @Schema(description = "Password — min 8 chars, must contain digit, uppercase, lowercase and special char (@#$%^&+=!)",
            example = "Str0ng@Pass!", minLength = 8, maxLength = 100,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 100, message = "Password must be at least 8 characters")
    @Pattern(regexp = "^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[@#$%^&+=!]).*$",
             message = "Password must contain at least one digit, one lowercase, one uppercase and one special character (@#$%^&+=!)")
    private String password;

    @Schema(description = "Display name shown in the UI (defaults to username if omitted)",
            example = "Alice Smith", maxLength = 100)
    @Size(max = 100, message = "Display name cannot exceed 100 characters")
    private String displayName;
}
