package com.rippletalk.integration.messaging;

import com.rippletalk.model.Group;
import com.rippletalk.model.Message;
import com.rippletalk.model.User;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Group messaging workflow — history and access control")
class GroupMessageWorkflowTest extends BaseIntegrationTest {

    private User  alice;
    private User  bob;
    private User  charlie;
    private Group group;
    private String aliceToken;
    private String bobToken;
    private String charlieToken;

    @Override
    protected void extraSetup() {
        alice   = persistUser("alice",   "alice@example.com");
        bob     = persistUser("bob",     "bob@example.com");
        charlie = persistUser("charlie", "charlie@example.com");
        group   = persistGroup(alice, "Test Group", bob);

        aliceToken   = bearerToken(alice);
        bobToken     = bearerToken(bob);
        charlieToken = bearerToken(charlie);
    }


    @Nested
    @DisplayName("GET /api/groups/{groupId}/messages — group history")
    class GroupHistory {

        @Test
        @DisplayName("200 — member retrieves group message history")
        void memberGetsHistory() throws Exception {
            persistGroupMessage(alice, group, "Hello group!");
            persistGroupMessage(bob,   group, "Hey Alice!");

            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(2))
                    .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("200 — returns empty page when no messages")
        void emptyHistory() throws Exception {
            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isEmpty());
        }

        @Test
        @DisplayName("200 — pagination respected")
        void pagination() throws Exception {
            for (int i = 1; i <= 7; i++) {
                persistGroupMessage(alice, group, "Msg " + i);
            }
            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId())
                            .param("size", "3")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(3))
                    .andExpect(jsonPath("$.totalElements").value(7));
        }

        @Test
        @DisplayName("200 — does NOT include soft-deleted messages")
        void excludesSoftDeleted() throws Exception {
            Message visible = persistGroupMessage(alice, group, "Visible");
            Message deleted = persistGroupMessage(alice, group, "Deleted");
            deleted.setDeleted(true);
            messageRepository.save(deleted);

            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(1))
                    .andExpect(jsonPath("$.content[0].content").value("Visible"));
        }

        @Test
        @DisplayName("403 — non-member cannot access group history")
        void nonMemberForbidden() throws Exception {
            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId())
                            .header("Authorization", charlieToken))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("401 — unauthenticated request rejected")
        void unauthenticated() throws Exception {
            mockMvc.perform(get("/api/v1/groups/{id}/messages", group.getId()))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("404 — non-existent group returns 404")
        void groupNotFound() throws Exception {
            mockMvc.perform(get("/api/v1/groups/{id}/messages", "no-such-group")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNotFound());
        }
    }
}
