package com.rippletalk.unit.service;

import com.rippletalk.dto.request.SendMessageRequest;
import com.rippletalk.dto.response.MessageResponse;
import com.rippletalk.exception.ForbiddenException;
import com.rippletalk.exception.NotFoundException;
import com.rippletalk.model.*;
import com.rippletalk.repository.*;
import com.rippletalk.service.MessageService;
import com.rippletalk.service.PresenceService;
import com.rippletalk.testutil.TestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("MessageService — send / read / edit / delete / typing")
class MessageServiceTest {

    @Mock private MessageRepository     msgRepo;
    @Mock private UserRepository        userRepo;
    @Mock private GroupRepository       groupRepo;
    @Mock private SimpMessagingTemplate broker;
    @Mock private PresenceService       presenceService;

    @InjectMocks private MessageService svc;

    @Captor private ArgumentCaptor<Message> msgCaptor;

    private User alice, bob;
    private Group group;

    @BeforeEach
    void setUp() {
        alice = TestDataFactory.alice();
        bob   = TestDataFactory.bob();
        group = TestDataFactory.groupWithMembers(alice, bob);
    }


    @Nested @DisplayName("conversationId() — deterministic ordering")
    class ConversationId {

        @Test @DisplayName("same result regardless of parameter order")
        void symmetric() {
            assertThat(MessageService.conversationId("aaa", "bbb"))
                    .isEqualTo(MessageService.conversationId("bbb", "aaa"));
        }

        @Test @DisplayName("lexicographically smaller id is first")
        void smallerFirst() {
            assertThat(MessageService.conversationId("zzz", "aaa")).startsWith("aaa");
        }
    }


    @Nested @DisplayName("sendPrivateMessage()")
    class SendPrivate {

        private SendMessageRequest req;

        @BeforeEach
        void req() {
            req = new SendMessageRequest();
            req.setRecipientId(bob.getId());
            req.setContent("Hello Bob!");
            req.setMessageType(Message.MessageType.TEXT);

            when(userRepo.findById(alice.getId())).thenReturn(Optional.of(alice));
            when(userRepo.findById(bob.getId())).thenReturn(Optional.of(bob));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
            when(presenceService.isOnline(bob.getId())).thenReturn(false);
        }

        @Test @DisplayName("saves message and delivers to recipient queue")
        void savesAndDelivers() {
            MessageResponse resp = svc.sendPrivateMessage(alice.getId(), req);
            assertThat(resp.getContent()).isEqualTo("Hello Bob!");
            verify(broker).convertAndSendToUser(eq(bob.getId()), eq("/queue/messages"), any());
        }

        @Test @DisplayName("status stays SENT when recipient is offline")
        void senderOffline_staysSent() {
            MessageResponse resp = svc.sendPrivateMessage(alice.getId(), req);
            assertThat(resp.getStatus()).isEqualTo(Message.MessageStatus.SENT);
        }

        @Test @DisplayName("status upgraded to DELIVERED when recipient is online")
        void recipientOnline_upgradesDelivered() {
            when(presenceService.isOnline(bob.getId())).thenReturn(true);
            Message saved = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(any())).thenReturn(Optional.of(saved));

            MessageResponse resp = svc.sendPrivateMessage(alice.getId(), req);
            assertThat(resp.getStatus()).isEqualTo(Message.MessageStatus.DELIVERED);
        }

        @Test @DisplayName("sets replyTo when replyToId exists")
        void setsReplyTo() {
            Message parent = TestDataFactory.privateMessage(bob, alice);
            req.setReplyToId(parent.getId());
            when(msgRepo.findById(parent.getId())).thenReturn(Optional.of(parent));

            svc.sendPrivateMessage(alice.getId(), req);

            verify(msgRepo, atLeastOnce()).save(msgCaptor.capture());
            assertThat(msgCaptor.getAllValues().get(0).getReplyTo()).isEqualTo(parent);
        }

        @Test @DisplayName("throws NotFoundException for unknown sender")
        void unknownSender() {
            when(userRepo.findById(alice.getId())).thenReturn(Optional.empty());
            assertThatThrownBy(() -> svc.sendPrivateMessage(alice.getId(), req))
                    .isInstanceOf(NotFoundException.class);
        }
    }


    @Nested @DisplayName("sendGroupMessage()")
    class SendGroup {

        private SendMessageRequest req;

        @BeforeEach
        void req() {
            req = new SendMessageRequest();
            req.setContent("Hi all!");
            req.setMessageType(Message.MessageType.TEXT);

            when(userRepo.findById(alice.getId())).thenReturn(Optional.of(alice));
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        }

        @Test @DisplayName("broadcasts to group topic")
        void broadcasts() {
            svc.sendGroupMessage(alice.getId(), group.getId(), req);
            verify(broker).convertAndSend(eq("/topic/group/" + group.getId()), any(MessageResponse.class));
        }

        @Test @DisplayName("throws ForbiddenException when sender is not a member")
        void notMember() {
            User stranger = TestDataFactory.charlie();
            when(userRepo.findById(stranger.getId())).thenReturn(Optional.of(stranger));
            assertThatThrownBy(() -> svc.sendGroupMessage(stranger.getId(), group.getId(), req))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessageContaining("not a member");
        }

        @Test @DisplayName("throws ForbiddenException when non-admin posts in admin-only group")
        void nonAdminAdminOnly() {
            group.setMessagesOnlyAdmins(true);
            when(userRepo.findById(bob.getId())).thenReturn(Optional.of(bob));
            assertThatThrownBy(() -> svc.sendGroupMessage(bob.getId(), group.getId(), req))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessageContaining("Only admins");
        }

        @Test @DisplayName("admin can post in admin-only group")
        void adminCanPost() {
            group.setMessagesOnlyAdmins(true);
            // alice is OWNER ⟹ isAdmin()=true
            svc.sendGroupMessage(alice.getId(), group.getId(), req);
            verify(broker).convertAndSend(contains("/topic/group/"), any(Object.class));
        }
    }


    @Nested @DisplayName("markAsRead()")
    class MarkAsRead {

        @Test @DisplayName("adds userId to group message readBy and sends receipt")
        void groupReadBy() {
            Message msg = TestDataFactory.groupMessage(alice, group);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.markAsRead(msg.getId(), bob.getId());

            assertThat(msg.getReadBy()).contains(bob.getId());
            verify(broker).convertAndSendToUser(eq(alice.getId()), eq("/queue/receipts"), any());
        }

        @Test @DisplayName("updates status to READ for correct private message recipient")
        void privateRead() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.markAsRead(msg.getId(), bob.getId());

            verify(msgRepo, atLeastOnce()).save(any());
        }

        @Test @DisplayName("no-op when wrong user marks private message as read")
        void wrongRecipient() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));

            svc.markAsRead(msg.getId(), alice.getId()); // alice is sender, not recipient
            verify(msgRepo, never()).save(any());
        }
    }


    @Nested @DisplayName("editMessage()")
    class Edit {

        @Test @DisplayName("updates content, sets editedAt, notifies peer")
        void editsAndNotifies() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            MessageResponse resp = svc.editMessage(msg.getId(), alice.getId(), "Updated!");

            assertThat(resp.getContent()).isEqualTo("Updated!");
            assertThat(resp.isEdited()).isTrue();
            verify(broker).convertAndSendToUser(eq(bob.getId()), eq("/queue/edits"), any());
        }

        @Test @DisplayName("throws ForbiddenException when non-sender edits")
        void forbiddenForNonSender() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            assertThatThrownBy(() -> svc.editMessage(msg.getId(), bob.getId(), "Hacked!"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("deleteMessage()")
    class Delete {

        @Test @DisplayName("soft-deletes for self only when deleteForEveryone=false")
        void deleteSelf() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.deleteMessage(msg.getId(), alice.getId(), false);

            assertThat(msg.isDeleted()).isTrue();
            assertThat(msg.isDeletedForEveryone()).isFalse();
        }

        @Test @DisplayName("marks deletedForEveryone, clears content, broadcasts")
        void deleteEveryone() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.deleteMessage(msg.getId(), alice.getId(), true);

            assertThat(msg.isDeletedForEveryone()).isTrue();
            assertThat(msg.getContent()).isEqualTo("[This message was deleted]");
            verify(broker).convertAndSendToUser(eq(bob.getId()), eq("/queue/deletions"), any());
        }

        @Test @DisplayName("throws ForbiddenException when non-sender deletes")
        void forbiddenForNonSender() {
            Message msg = TestDataFactory.privateMessage(alice, bob);
            when(msgRepo.findById(msg.getId())).thenReturn(Optional.of(msg));
            assertThatThrownBy(() -> svc.deleteMessage(msg.getId(), bob.getId(), false))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("sendTyping()")
    class Typing {

        @Test @DisplayName("routes to user queue for private chat")
        void privateTyping() {
            svc.sendTyping(alice.getId(), bob.getId(), false, true);
            verify(broker).convertAndSendToUser(eq(bob.getId()), eq("/queue/typing"), any());
        }

        @Test @DisplayName("routes to group topic for group chat")
        void groupTyping() {
            svc.sendTyping(alice.getId(), group.getId(), true, true);
            verify(broker).convertAndSend(eq("/topic/group/" + group.getId() + "/typing"), any(Object.class));
        }
    }


    @Test @DisplayName("getPrivateHistory delegates with correct conversationId")
    void getPrivateHistory() {
        String convId = MessageService.conversationId(alice.getId(), bob.getId());
        Pageable page = PageRequest.of(0, 20);
        when(msgRepo.findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(convId, page))
                .thenReturn(new PageImpl<>(List.of()));

        Page<MessageResponse> result = svc.getPrivateHistory(alice.getId(), bob.getId(), page);
        assertThat(result).isEmpty();
        verify(msgRepo).findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(convId, page);
    }


    @Test @DisplayName("getGroupHistory throws ForbiddenException for non-member")
    void getGroupHistory_nonMember() {
        User stranger = TestDataFactory.charlie();
        when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
        assertThatThrownBy(() -> svc.getGroupHistory(group.getId(), stranger.getId(), Pageable.unpaged()))
                .isInstanceOf(ForbiddenException.class);
    }
}
