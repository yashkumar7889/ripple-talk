package com.rippletalk.dto.request;

import com.rippletalk.model.Message;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.*;

@Schema(description = "Payload for sending a private or group message over WebSocket")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class SendMessageRequest {

    @Schema(description = "Recipient user UUID — required for 1-to-1 private messages",
            example = "550e8400-e29b-41d4-a716-446655440000")
    private String recipientId;

    @Schema(description = "Text content of the message (optional when sending media)",
            example = "Hello! How are you?", maxLength = 65535)
    @Size(max = 65535, message = "Content too long")
    private String content;

    @Schema(description = "Type of message content",
            example = "TEXT", defaultValue = "TEXT")
    @Builder.Default
    private Message.MessageType messageType = Message.MessageType.TEXT;

    @Schema(description = "Pre-signed URL pointing to an uploaded media file",
            example = "https://cdn.rippletalk.com/media/image.jpg")
    private String mediaUrl;

    @Schema(description = "MIME type of the uploaded media",
            example = "image/jpeg")
    private String mediaType;

    @Schema(description = "Size of the media file in bytes", example = "204800")
    private Long mediaSize;

    @Schema(description = "URL of a thumbnail for video or document previews",
            example = "https://cdn.rippletalk.com/thumbs/image_thumb.jpg")
    private String thumbnailUrl;

    @Schema(description = "UUID of the message being replied to (threading support)",
            example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
    private String replyToId;
}
