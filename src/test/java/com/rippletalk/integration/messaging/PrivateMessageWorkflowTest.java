package com.rippletalk.integration.messaging;

import com.rippletalk.model.Message;
import com.rippletalk.model.User;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Private messaging workflow — history / edit / delete")
class PrivateMessageWorkflowTest extends BaseIntegrationTest {

    private User   alice;
    private User   bob;
    private String aliceToken;
    private String bobToken;

    @Override
    protected void extraSetup() {
        alice      = persistUser("alice", "alice@example.com");
        bob        = persistUser("bob",   "bob@example.com");
        aliceToken = bearerToken(alice);
        bobToken   = bearerToken(bob);
    }


    @Nested
    @DisplayName("GET /api/messages/conversation/{userId} — history retrieval")
    class ConversationHistory {

        @Test
        @DisplayName("200 — returns all messages between two users")
        void returnsBothDirections() throws Exception {
            persistPrivateMessage(alice, bob,   "Hello Bob!");
            persistPrivateMessage(bob,   alice, "Hi Alice!");

            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("200 — empty page when no messages exist")
        void emptyHistory() throws Exception {
            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isEmpty());
        }

        @Test
        @DisplayName("200 — does NOT include soft-deleted messages")
        void excludesSoftDeleted() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Delete me");
            msg.setDeleted(true);
            messageRepository.save(msg);
            persistPrivateMessage(alice, bob, "Keep me");

            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].content").value("Keep me"));
        }

        @Test
        @DisplayName("200 — isolates conversation from other pairs")
        void isolatesConversations() throws Exception {
            User charlie = persistUser("charlie", "charlie@example.com");
            persistPrivateMessage(alice, bob,     "To Bob");
            persistPrivateMessage(alice, charlie, "To Charlie");

            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].content").value("To Bob"));
        }

        @Test
        @DisplayName("200 — pagination respected (size=2 returns 2 of 5)")
        void paginationRespected() throws Exception {
            for (int i = 1; i <= 5; i++) {
                persistPrivateMessage(alice, bob, "Message " + i);
            }
            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .param("size", "2")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.totalElements").value(5))
                    .andExpect(jsonPath("$.totalPages").value(3));
        }

        @Test
        @DisplayName("401 — unauthenticated request rejected")
        void unauthenticated() throws Exception {
            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId()))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("PATCH /api/messages/{id} — message editing")
    class EditMessage {

        @Test
        @DisplayName("200 — sender edits own message, content and editedAt updated")
        void senderEditsOwn() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Original text");

            mockMvc.perform(patch("/api/v1/messages/{id}", msg.getId())
                            .header("Authorization", aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("content", "Edited text"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").value("Edited text"))
                    .andExpect(jsonPath("$.edited").value(true));

            Message updated = messageRepository.findById(msg.getId()).orElseThrow();
            assertThat(updated.getContent()).isEqualTo("Edited text");
            assertThat(updated.getEditedAt()).isNotNull();
        }

        @Test
        @DisplayName("403 — recipient cannot edit sender's message")
        void recipientCannotEdit() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Alice's message");

            mockMvc.perform(patch("/api/v1/messages/{id}", msg.getId())
                            .header("Authorization", bobToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("content", "Hacked!"))))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("404 — editing non-existent message returns 404")
        void notFound() throws Exception {
            mockMvc.perform(patch("/api/v1/messages/{id}", "non-existent-id")
                            .header("Authorization", aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("content", "anything"))))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("401 — unauthenticated edit rejected")
        void unauthenticated() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "test");
            mockMvc.perform(patch("/api/v1/messages/{id}", msg.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("content", "x"))))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("DELETE /api/messages/{id} — message deletion")
    class DeleteMessage {

        @Test
        @DisplayName("204 — sender soft-deletes for self (everyone=false)")
        void deleteSelf() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Delete me");

            mockMvc.perform(delete("/api/v1/messages/{id}", msg.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNoContent());

            Message deleted = messageRepository.findById(msg.getId()).orElseThrow();
            assertThat(deleted.isDeleted()).isTrue();
            assertThat(deleted.isDeletedForEveryone()).isFalse();
            assertThat(deleted.getContent()).isEqualTo("Delete me"); // content preserved for self-delete
        }

        @Test
        @DisplayName("204 — ?everyone=true clears content for all parties")
        void deleteForEveryone() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Delete for everyone");

            mockMvc.perform(delete("/api/v1/messages/{id}", msg.getId())
                            .param("everyone", "true")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNoContent());

            Message deleted = messageRepository.findById(msg.getId()).orElseThrow();
            assertThat(deleted.isDeletedForEveryone()).isTrue();
            assertThat(deleted.getContent()).isEqualTo("[This message was deleted]");
        }

        @Test
        @DisplayName("403 — non-sender cannot delete another user's message")
        void nonSenderCannotDelete() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "Not yours");

            mockMvc.perform(delete("/api/v1/messages/{id}", msg.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("404 — deleting non-existent message returns 404")
        void notFound() throws Exception {
            mockMvc.perform(delete("/api/v1/messages/{id}", "does-not-exist")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("401 — unauthenticated delete rejected")
        void unauthenticated() throws Exception {
            Message msg = persistPrivateMessage(alice, bob, "test");
            mockMvc.perform(delete("/api/v1/messages/{id}", msg.getId()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("204 — deleted message no longer appears in history")
        void deletedMessageExcludedFromHistory() throws Exception {
            Message visible = persistPrivateMessage(alice, bob, "Visible");
            Message deleted = persistPrivateMessage(alice, bob, "Deleted");
            deleted.setDeleted(true);
            messageRepository.save(deleted);

            mockMvc.perform(get("/api/v1/messages/conversation/{id}", bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].content").value("Visible"));
        }
    }
}
