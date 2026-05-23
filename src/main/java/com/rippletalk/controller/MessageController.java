package com.rippletalk.controller;

import com.rippletalk.config.ApiVersionConstants;
import com.rippletalk.dto.response.MessageResponse;
import com.rippletalk.exception.ErrorResponse;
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

import java.util.Map;

@Tag(
    name        = "Messages",
    description = "Retrieve paginated 1-to-1 conversation history, edit and delete messages. " +
                  "Base path: " + ApiVersionConstants.V1_MESSAGES
)
@SecurityRequirement(name = "BearerAuth")
@RestController
@RequestMapping(ApiVersionConstants.V1_MESSAGES)
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    @Operation(
        summary     = "Get 1-to-1 conversation history",
        description = """
            Returns a **paginated, newest-first** list of messages exchanged between the
            authenticated user and the specified peer.
            Soft-deleted messages are excluded.
            **Pagination defaults:** `page=0`, `size=50`, `sort=createdAt,DESC`.
            """
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Paginated message list",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                examples = @ExampleObject(value = """
                    {
                      "content": [{
                        "id": "msg-uuid", "content": "Hello!",
                        "messageType": "TEXT", "status": "READ",
                        "createdAt": "2024-01-15T10:30:00Z"
                      }],
                      "totalElements": 42, "totalPages": 1, "size": 50, "number": 0
                    }
                    """))),
        @ApiResponse(responseCode = "401", description = "Unauthenticated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @GetMapping("/conversation/{userId}")
    public Page<MessageResponse> getConversation(
            @Parameter(description = "UUID of the other user in the conversation",
                       example = "550e8400-e29b-41d4-a716-446655440000", required = true)
            @PathVariable String userId,
            @AuthenticationPrincipal UserDetails principal,
            @PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return messageService.getPrivateHistory(principal.getUsername(), userId, pageable);
    }

    @Operation(
        summary     = "Edit a message",
        description = """
            Updates the text `content` of a message. Only the **original sender** may edit.
            The updated message is also pushed in real-time via WebSocket.
            """
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Message updated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = MessageResponse.class))),
        @ApiResponse(responseCode = "403", description = "Caller is not the message sender",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Message not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Unauthenticated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PatchMapping("/{messageId}")
    public MessageResponse editMessage(
            @Parameter(description = "UUID of the message to edit", required = true,
                       example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String messageId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "New message content", required = true,
                content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    examples = @ExampleObject(value = "{\"content\": \"Updated message text\"}")))
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserDetails principal) {
        return messageService.editMessage(messageId, principal.getUsername(), body.get("content"));
    }

    @Operation(
        summary     = "Delete a message",
        description = """
            Deletes a message. Only the **original sender** may delete.

            | `everyone` param | Behaviour |
            |---|---|
            | `false` (default) | Soft-delete for the caller only |
            | `true` | Replaces content with `[This message was deleted]` for all participants |
            """
    )
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Message deleted"),
        @ApiResponse(responseCode = "403", description = "Caller is not the message sender",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Message not found",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Unauthenticated",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = ErrorResponse.class)))
    })
    @DeleteMapping("/{messageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMessage(
            @Parameter(description = "UUID of the message to delete", required = true,
                       example = "550e8400-e29b-41d4-a716-446655440000")
            @PathVariable String messageId,
            @Parameter(description = "Set to `true` to delete for all participants",
                       example = "false")
            @RequestParam(defaultValue = "false") boolean everyone,
            @AuthenticationPrincipal UserDetails principal) {
        messageService.deleteMessage(messageId, principal.getUsername(), everyone);
    }
}
