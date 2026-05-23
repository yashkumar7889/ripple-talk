package com.rippletalk.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.*;

import java.util.List;

@Schema(description = "Payload to create a new group chat")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class CreateGroupRequest {

    @Schema(description = "Display name of the group",
            example = "Backend Team", minLength = 1, maxLength = 100,
            requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "Group name is required")
    @Size(min = 1, max = 100, message = "Group name must be 1–100 characters")
    private String name;

    @Schema(description = "Optional description of the group's purpose",
            example = "Discussion channel for the backend team", maxLength = 500)
    @Size(max = 500, message = "Description cannot exceed 500 characters")
    private String description;

    @Schema(description = "URL of the group icon/avatar",
            example = "https://cdn.rippletalk.com/icons/team.png")
    private String iconUrl;

    @Schema(description = "List of user UUIDs to add as initial members " +
                          "(the creator is always added automatically as OWNER)",
            example = "[\"uid-1\", \"uid-2\", \"uid-3\"]")
    @Size(max = 255, message = "Cannot add more than 255 members at creation")
    private List<String> memberIds;

    @Schema(description = "When true, only admins can send messages; members can only read",
            example = "false", defaultValue = "false")
    @Builder.Default
    private boolean messagesOnlyAdmins = false;
}
