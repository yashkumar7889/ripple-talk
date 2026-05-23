package com.rippletalk.dto.response;

import com.rippletalk.model.Message;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.time.Instant;
import java.util.Set;

@Schema(description = "A single chat message — returned by REST history endpoints and pushed over WebSocket")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class MessageResponse {

    @Schema(description = "Unique message UUID", example = "msg-uuid-1234")
    private String id;

    @Schema(description = "Conversation ID — sorted composite of both user IDs for 1-to-1, or the group ID",
            example = "user-id-A_user-id-B")
    private String conversationId;

    @Schema(description = "UUID of the user who sent this message", example = "uid-alice")
    private String senderId;

    @Schema(description = "Username of the sender", example = "alice_smith")
    private String senderUsername;

    @Schema(description = "Display name of the sender", example = "Alice Smith")
    private String senderDisplayName;

    @Schema(description = "UUID of the recipient — present only for 1-to-1 messages, null for group messages",
            example = "uid-bob", nullable = true)
    private String recipientId;

    @Schema(description = "UUID of the group — present only for group messages, null for private messages",
            example = "grp-uuid-5678", nullable = true)
    private String groupId;

    @Schema(description = "Text content of the message. '[This message was deleted]' if deletedForEveryone=true",
            example = "Hello! How are you?")
    private String content;

    @Schema(description = "Type of content", example = "TEXT")
    private Message.MessageType messageType;

    @Schema(description = "Delivery/read status of the message", example = "DELIVERED")
    private Message.MessageStatus status;

    @Schema(description = "URL of an attached media file", example = "https://cdn.rippletalk.com/media/photo.jpg",
            nullable = true)
    private String mediaUrl;

    @Schema(description = "MIME type of the media", example = "image/jpeg", nullable = true)
    private String mediaType;

    @Schema(description = "File size in bytes", example = "204800", nullable = true)
    private Long mediaSize;

    @Schema(description = "Thumbnail URL for video or document previews", nullable = true)
    private String thumbnailUrl;

    @Schema(description = "UUID of the message being replied to (threading)", nullable = true,
            example = "msg-uuid-parent")
    private String replyToId;

    @Schema(description = "Set of user UUIDs who have read this message (group messages only)")
    private Set<String> readBy;

    @Schema(description = "True when this message was soft-deleted for the sender only", example = "false")
    private boolean deleted;

    @Schema(description = "True when this message was deleted for all participants", example = "false")
    private boolean deletedForEveryone;

    @Schema(description = "True when the message content has been edited", example = "false")
    private boolean edited;

    @Schema(description = "ISO-8601 timestamp when the message was created", example = "2024-01-15T10:30:00Z")
    private Instant createdAt;

    @Schema(description = "ISO-8601 timestamp of the last edit (null if never edited)", nullable = true)
    private Instant editedAt;

    public static MessageResponse from(Message msg) {
        return MessageResponse.builder()
                .id(msg.getId())
                .conversationId(msg.getConversationId())
                .senderId(msg.getSender().getId())
                .senderUsername(msg.getSender().getUsername())
                .senderDisplayName(msg.getSender().getDisplayName())
                .recipientId(msg.getRecipient() != null ? msg.getRecipient().getId() : null)
                .groupId(msg.getGroup()     != null ? msg.getGroup().getId()     : null)
                .content(msg.isDeletedForEveryone() ? "[This message was deleted]" : msg.getContent())
                .messageType(msg.getMessageType())
                .status(msg.getStatus())
                .mediaUrl(msg.getMediaUrl())
                .mediaType(msg.getMediaType())
                .mediaSize(msg.getMediaSize())
                .thumbnailUrl(msg.getThumbnailUrl())
                .replyToId(msg.getReplyTo() != null ? msg.getReplyTo().getId() : null)
                .readBy(msg.getReadBy())
                .deleted(msg.isDeleted())
                .deletedForEveryone(msg.isDeletedForEveryone())
                .edited(msg.getEditedAt() != null)
                .createdAt(msg.getCreatedAt())
                .editedAt(msg.getEditedAt())
                .build();
    }
}
