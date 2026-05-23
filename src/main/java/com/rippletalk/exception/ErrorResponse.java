package com.rippletalk.exception;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.time.Instant;
import java.util.Map;

@Schema(description = "Standard error payload returned when a request fails")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class ErrorResponse {

    @Schema(description = "HTTP status code", example = "400")
    private int status;

    @Schema(description = "Short HTTP reason phrase", example = "Bad Request")
    private String error;

    @Schema(description = "Human-readable description of what went wrong",
            example = "Email is already registered")
    private String message;

    @Schema(description = "Field-level validation errors (only present on 422 responses)",
            example = "{\"email\": \"Must be a valid email address\", \"password\": \"Too weak\"}",
            nullable = true)
    private Map<String, String> fieldErrors;

    @Schema(description = "ISO-8601 timestamp of when the error occurred",
            example = "2024-01-15T10:30:00Z")
    private Instant timestamp;
}
