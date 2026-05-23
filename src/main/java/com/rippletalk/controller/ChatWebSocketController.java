package com.rippletalk.controller;

import com.rippletalk.dto.request.SendMessageRequest;
import com.rippletalk.service.MessageService;
import com.rippletalk.service.PresenceService;
import com.rippletalk.service.RateLimiterService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.*;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Slf4j
@Controller
@RequiredArgsConstructor
public class ChatWebSocketController {

    private final MessageService    messageService;
    private final PresenceService   presenceService;
    private final RateLimiterService rateLimiter;


    @MessageMapping("/chat.private")
    public void privateMessage(
            @Valid @Payload SendMessageRequest req,
            Principal principal
    ) {
        String senderId = userId(principal);
        if (rateLimiter.isRateLimited(senderId, RateLimiterService.LimitType.MESSAGE)) {
            log.warn("Rate limit exceeded for user: {}", senderId);
            return;
        }
        try {
            messageService.sendPrivateMessage(senderId, req);
        } catch (Exception ex) {
            log.error("Private message error: {}", ex.getMessage());
        }
    }


    @MessageMapping("/chat.group/{groupId}")
    public void groupMessage(
            @DestinationVariable String groupId,
            @Valid @Payload SendMessageRequest req,
            Principal principal
    ) {
        String senderId = userId(principal);
        if (rateLimiter.isRateLimited(senderId, RateLimiterService.LimitType.MESSAGE)) return;
        try {
            messageService.sendGroupMessage(senderId, groupId, req);
        } catch (Exception ex) {
            log.error("Group message error: {}", ex.getMessage());
        }
    }


    @MessageMapping("/chat.typing.private")
    public void typingPrivate(@Payload TypingPayload payload, Principal principal) {
        messageService.sendTyping(userId(principal), payload.targetId(), false, payload.typing());
    }


    @MessageMapping("/chat.typing.group/{groupId}")
    public void typingGroup(
            @DestinationVariable String groupId,
            @Payload TypingPayload payload,
            Principal principal
    ) {
        messageService.sendTyping(userId(principal), groupId, true, payload.typing());
    }


    @MessageMapping("/chat.read")
    public void readReceipt(@Payload ReadReceiptPayload payload, Principal principal) {
        messageService.markAsRead(payload.messageId(), userId(principal));
    }


    @MessageMapping("/chat.presence")
    public void presence(@Payload PresencePayload payload, Principal principal) {
        presenceService.updatePresence(userId(principal), payload.status());
    }


    @MessageExceptionHandler
    @SendToUser("/queue/errors")
    public ErrorPayload handleError(Exception ex) {
        log.error("WebSocket handler error: {}", ex.getMessage());
        return new ErrorPayload(ex.getMessage());
    }


    private String userId(Principal principal) {
        if (principal instanceof org.springframework.security.core.Authentication auth
                && auth.getPrincipal() instanceof UserDetails ud) {
            return ud.getUsername(); // username is used as the user identifier in Spring Security
        }
        return principal.getName();
    }

    public record TypingPayload(String targetId, boolean typing) {}
    public record ReadReceiptPayload(String messageId) {}
    public record PresencePayload(String status) {}
    public record ErrorPayload(String message) {}
}
