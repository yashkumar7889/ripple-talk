package com.rippletalk.controller;

import com.rippletalk.config.ApiVersionConstants;
import com.rippletalk.dto.request.CreateGroupRequest;
import com.rippletalk.dto.response.GroupResponse;
import com.rippletalk.dto.response.MessageResponse;
import com.rippletalk.exception.ErrorResponse;
import com.rippletalk.service.GroupService;
import com.rippletalk.service.MessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@Tag(
    name        = "Groups",
    description = "Create and manage groups, member lists, admin roles, and invite links. " +
                  "Base path: " + ApiVersionConstants.V1_GROUPS
)
@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping(ApiVersionConstants.V1_GROUPS)
@RequiredArgsConstructor
public class GroupController {

    private final GroupService   groupService;
    private final MessageService messageService;

    @Operation(summary = "Create a new group",
        description = "Creates a new group. The caller becomes OWNER. Optional memberIds are added as MEMBERs.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Group created",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = GroupResponse.class))),
        @ApiResponse(responseCode = "422", description = "Validation failed",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Unauthenticated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupResponse createGroup(
            @Valid @RequestBody CreateGroupRequest req,
            @AuthenticationPrincipal UserDetails principal) {
        return groupService.createGroup(req, principal.getUsername());
    }

    @Operation(summary = "Get group details",
        description = "Returns group info, member list and role map. Caller must be a member.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Group details",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = GroupResponse.class))),
        @ApiResponse(responseCode = "403", description = "Caller is not a group member",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @GetMapping("/{groupId}")
    public GroupResponse getGroup(
            @Parameter(description = "UUID of the group", required = true)
            @PathVariable String groupId,
            @AuthenticationPrincipal UserDetails principal) {
        return groupService.getGroup(groupId, principal.getUsername());
    }

    @Operation(summary = "Add a member to the group",
        description = "Adds a user as MEMBER. Requires ADMIN or OWNER role.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Member added"),
        @ApiResponse(responseCode = "400", description = "Group is at capacity",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Caller lacks admin privileges",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group or user not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addMember(
            @Parameter(description = "UUID of the group", required = true) @PathVariable String groupId,
            @Parameter(description = "UUID of the user to add", required = true) @PathVariable String userId,
            @AuthenticationPrincipal UserDetails principal) {
        groupService.addMember(groupId, userId, principal.getUsername());
    }

    @Operation(summary = "Remove a member from the group",
        description = "Admins can remove any member. Any member can remove themselves. The OWNER cannot be removed by others.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Member removed"),
        @ApiResponse(responseCode = "403", description = "Caller lacks permission",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group or user not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @DeleteMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @Parameter(description = "UUID of the group", required = true) @PathVariable String groupId,
            @Parameter(description = "UUID of the user to remove", required = true) @PathVariable String userId,
            @AuthenticationPrincipal UserDetails principal) {
        groupService.removeMember(groupId, userId, principal.getUsername());
    }

    @Operation(summary = "Promote a member to admin",
        description = "Elevates a MEMBER to ADMIN role. Requires OWNER or ADMIN privilege.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Member promoted to admin"),
        @ApiResponse(responseCode = "403", description = "Caller lacks admin privilege",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group not found or user not a member",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/{groupId}/admins/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void promoteToAdmin(
            @Parameter(description = "UUID of the group", required = true) @PathVariable String groupId,
            @Parameter(description = "UUID of the member to promote", required = true) @PathVariable String userId,
            @AuthenticationPrincipal UserDetails principal) {
        groupService.promoteToAdmin(groupId, userId, principal.getUsername());
    }

    @Operation(summary = "Leave a group",
        description = "The caller leaves the group. If the OWNER leaves, ownership transfers. If the last member leaves, the group is deactivated.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Left the group successfully"),
        @ApiResponse(responseCode = "403", description = "Caller is not a member",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @DeleteMapping("/{groupId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leaveGroup(
            @Parameter(description = "UUID of the group", required = true)
            @PathVariable String groupId,
            @AuthenticationPrincipal UserDetails principal) {
        groupService.leaveGroup(groupId, principal.getUsername());
    }

    @Operation(summary = "Get group message history",
        description = "Returns paginated group messages (newest first). Caller must be a member. Default: page=0, size=50.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Paginated group message list"),
        @ApiResponse(responseCode = "403", description = "Caller is not a group member",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @GetMapping("/{groupId}/messages")
    public Page<MessageResponse> getGroupMessages(
            @Parameter(description = "UUID of the group", required = true)
            @PathVariable String groupId,
            @AuthenticationPrincipal UserDetails principal,
            @PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return messageService.getGroupHistory(groupId, principal.getUsername(), pageable);
    }

    @Operation(summary = "Generate a group invite link",
        description = "Creates a shareable invite code valid for 24 hours. Requires ADMIN or OWNER role.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Invite link generated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = GroupResponse.class),
                examples = @ExampleObject(value = """
                    {"id":"grp-uuid","inviteLink":"a3f9b2c1","inviteLinkExpiresAt":"2024-01-16T10:00:00Z"}
                    """))),
        @ApiResponse(responseCode = "403", description = "Caller lacks admin privilege",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Group not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/{groupId}/invite-link")
    public GroupResponse generateInviteLink(
            @Parameter(description = "UUID of the group", required = true)
            @PathVariable String groupId,
            @AuthenticationPrincipal UserDetails principal) {
        return groupService.generateInviteLink(groupId, principal.getUsername());
    }

    @Operation(summary = "Join a group via invite code",
        description = "Adds the authenticated user to a group using a shared invite code. Code must be valid and not expired.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Joined the group successfully"),
        @ApiResponse(responseCode = "400", description = "Code expired, user already a member, or group full",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class),
                examples = {
                    @ExampleObject(name = "expired",
                        value = "{\"status\":400,\"message\":\"Invite link has expired\"}"),
                    @ExampleObject(name = "alreadyMember",
                        value = "{\"status\":400,\"message\":\"You are already a member of this group\"}")
                })),
        @ApiResponse(responseCode = "404", description = "Invite code not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PostMapping("/join/{inviteCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void joinViaInvite(
            @Parameter(description = "Invite code from the shared link", required = true,
                       example = "a3f9b2c1d8e4")
            @PathVariable String inviteCode,
            @AuthenticationPrincipal UserDetails principal) {
        groupService.joinViaInviteLink(inviteCode, principal.getUsername());
    }
}
