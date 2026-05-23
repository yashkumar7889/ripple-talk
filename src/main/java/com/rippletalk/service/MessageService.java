package com.rippletalk.service;

import com.rippletalk.dto.request.SendMessageRequest;
import com.rippletalk.dto.response.MessageResponse;
import com.rippletalk.exception.ForbiddenException;
import com.rippletalk.exception.NotFoundException;
import com.rippletalk.model.*;
import com.rippletalk.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final MessageRepository    messageRepository;
    private final UserRepository       userRepository;
    private final GroupRepository      groupRepository;
    private final SimpMessagingTemplate broker;
    private final PresenceService      presenceService;


    @Transactional
    public MessageResponse sendPrivateMessage(String senderId, SendMessageRequest req) {
        User sender    = getUser(senderId);
        User recipient = getUser(req.getRecipientId());

        String convId = conversationId(senderId, req.getRecipientId());

        Message msg = Message.builder()
                .sender(sender)
                .recipient(recipient)
                .conversationId(convId)
                .content(req.getContent())
                .messageType(req.getMessageType())
                .mediaUrl(req.getMediaUrl())
                .mediaType(req.getMediaType())
                .mediaSize(req.getMediaSize())
                .thumbnailUrl(req.getThumbnailUrl())
                .status(Message.MessageStatus.SENT)
                .build();

        if (req.getReplyToId() != null)
            messageRepository.findById(req.getReplyToId()).ifPresent(msg::setReplyTo);

        msg = messageRepository.save(msg);
        MessageResponse response = MessageResponse.from(msg);

        broker.convertAndSendToUser(recipient.getId(), "/queue/messages", response);

        if (presenceService.isOnline(recipient.getId())) {
            updateStatus(msg.getId(), Message.MessageStatus.DELIVERED, senderId);
            response.setStatus(Message.MessageStatus.DELIVERED);
        }

        log.debug("Private message {} -> {}", senderId, recipient.getId());
        return response;
    }


    @Transactional
    public MessageResponse sendGroupMessage(String senderId, String groupId,
                                             SendMessageRequest req) {
        User  sender = getUser(senderId);
        Group group  = getGroup(groupId);

        if (!group.isMember(senderId))
            throw new ForbiddenException("You are not a member of this group");
        if (group.isMessagesOnlyAdmins() && !group.isAdmin(senderId))
            throw new ForbiddenException("Only admins can send messages in this group");

        Message msg = Message.builder()
                .sender(sender)
                .group(group)
                .conversationId(groupId)
                .content(req.getContent())
                .messageType(req.getMessageType())
                .mediaUrl(req.getMediaUrl())
                .mediaType(req.getMediaType())
                .mediaSize(req.getMediaSize())
                .thumbnailUrl(req.getThumbnailUrl())
                .status(Message.MessageStatus.SENT)
                .build();

        if (req.getReplyToId() != null)
            messageRepository.findById(req.getReplyToId()).ifPresent(msg::setReplyTo);

        msg = messageRepository.save(msg);
        MessageResponse response = MessageResponse.from(msg);

        broker.convertAndSend("/topic/group/" + groupId, response);

        log.debug("Group message {} -> group {}", senderId, groupId);
        return response;
    }


    @Transactional
    public void markAsRead(String messageId, String userId) {
        Message msg = getMessage(messageId);

        if (msg.getGroup() != null) {
            msg.getReadBy().add(userId);
            messageRepository.save(msg);
            broker.convertAndSendToUser(msg.getSender().getId(), "/queue/receipts",
                    new Receipt(messageId, userId, "READ", Instant.now()));
        } else if (msg.getRecipient() != null && msg.getRecipient().getId().equals(userId)) {
            updateStatus(messageId, Message.MessageStatus.READ, userId);
        }
    }

    @Transactional
    public void updateStatus(String messageId, Message.MessageStatus status, String actorId) {
        Message msg = getMessage(messageId);
        msg.setStatus(status);
        messageRepository.save(msg);
        broker.convertAndSendToUser(msg.getSender().getId(), "/queue/receipts",
                new Receipt(messageId, actorId, status.name(), Instant.now()));
    }


    public void sendTyping(String senderId, String targetId, boolean isGroup, boolean typing) {
        TypingEvent event = new TypingEvent(senderId, typing, Instant.now());
        if (isGroup) {
            broker.convertAndSend("/topic/group/" + targetId + "/typing", event);
        } else {
            broker.convertAndSendToUser(targetId, "/queue/typing", event);
        }
    }


    @Transactional(readOnly = true)
    public Page<MessageResponse> getPrivateHistory(String userId1, String userId2, Pageable page) {
        return messageRepository
                .findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(
                        conversationId(userId1, userId2), page)
                .map(MessageResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<MessageResponse> getGroupHistory(String groupId, String requesterId, Pageable page) {
        if (!getGroup(groupId).isMember(requesterId))
            throw new ForbiddenException("Not a member of this group");
        return messageRepository
                .findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(groupId, page)
                .map(MessageResponse::from);
    }


    @Transactional
    public MessageResponse editMessage(String messageId, String userId, String newContent) {
        Message msg = getMessage(messageId);
        if (!msg.getSender().getId().equals(userId))
            throw new ForbiddenException("Cannot edit another user's message");

        msg.setContent(newContent);
        msg.setEditedAt(Instant.now());
        msg = messageRepository.save(msg);
        MessageResponse response = MessageResponse.from(msg);

        if (msg.getGroup() != null)
            broker.convertAndSend("/topic/group/" + msg.getGroup().getId() + "/edits", response);
        else
            broker.convertAndSendToUser(msg.getRecipient().getId(), "/queue/edits", response);

        return response;
    }

    @Transactional
    public void deleteMessage(String messageId, String userId, boolean deleteForEveryone) {
        Message msg = getMessage(messageId);
        if (!msg.getSender().getId().equals(userId))
            throw new ForbiddenException("Cannot delete another user's message");

        if (deleteForEveryone) {
            msg.setDeletedForEveryone(true);
            msg.setContent("[This message was deleted]");
            messageRepository.save(msg);
            broadcastDeletion(msg, userId);
        } else {
            msg.setDeleted(true);
            messageRepository.save(msg);
        }
    }


    public static String conversationId(String id1, String id2) {
        return id1.compareTo(id2) < 0 ? id1 + "_" + id2 : id2 + "_" + id1;
    }

    private void broadcastDeletion(Message msg, String deletedBy) {
        var event = new DeletionEvent(msg.getId(), deletedBy, Instant.now());
        if (msg.getGroup() != null)
            broker.convertAndSend("/topic/group/" + msg.getGroup().getId() + "/deletions", event);
        else
            broker.convertAndSendToUser(msg.getRecipient().getId(), "/queue/deletions", event);
    }

    private User getUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
    }

    private Group getGroup(String id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Group not found: " + id));
    }

    private Message getMessage(String id) {
        return messageRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Message not found: " + id));
    }


    public record Receipt(String messageId, String userId, String status, Instant timestamp) {}
    public record TypingEvent(String userId, boolean typing, Instant timestamp) {}
    public record DeletionEvent(String messageId, String deletedBy, Instant timestamp) {}
}
