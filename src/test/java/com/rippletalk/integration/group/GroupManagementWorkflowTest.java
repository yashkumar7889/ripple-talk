package com.rippletalk.integration.group;

import com.rippletalk.dto.request.CreateGroupRequest;
import com.rippletalk.model.Group;
import com.rippletalk.model.User;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Group management workflow — create / members / roles / invite / leave")
class GroupManagementWorkflowTest extends BaseIntegrationTest {

    private User   alice;
    private User   bob;
    private User   charlie;
    private String aliceToken;
    private String bobToken;
    private String charlieToken;

    @Override
    protected void extraSetup() {
        alice   = persistUser("alice",   "alice@example.com");
        bob     = persistUser("bob",     "bob@example.com");
        charlie = persistUser("charlie", "charlie@example.com");

        aliceToken   = bearerToken(alice);
        bobToken     = bearerToken(bob);
        charlieToken = bearerToken(charlie);
    }


    @Nested
    @DisplayName("POST /api/groups — group creation")
    class CreateGroup {

        @Test
        @DisplayName("201 — creates group; creator becomes OWNER")
        void createsGroup() throws Exception {
            mockMvc.perform(post("/api/v1/groups")
                            .header("Authorization", aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(CreateGroupRequest.builder()
                                    .name("Study Group")
                                    .description("For studying")
                                    .memberIds(List.of(bob.getId()))
                                    .build())))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name").value("Study Group"))
                    .andExpect(jsonPath("$.createdByUsername").value("alice"))
                    .andExpect(jsonPath("$.memberCount").value(2));

            assertThat(groupRepository.findAll()).hasSize(1);
        }

        @Test
        @DisplayName("201 — group with no initial members (creator only)")
        void creatorOnly() throws Exception {
            mockMvc.perform(post("/api/v1/groups")
                            .header("Authorization", aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(CreateGroupRequest.builder()
                                    .name("Solo Group")
                                    .build())))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.memberCount").value(1));
        }

        @Test
        @DisplayName("422 — blank group name is rejected")
        void blankName() throws Exception {
            mockMvc.perform(post("/api/v1/groups")
                            .header("Authorization", aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(CreateGroupRequest.builder().name("").build())))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        @DisplayName("401 — unauthenticated create rejected")
        void unauthenticated() throws Exception {
            mockMvc.perform(post("/api/v1/groups")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(CreateGroupRequest.builder().name("G").build())))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("GET /api/groups/{id} — group retrieval")
    class GetGroup {

        @Test
        @DisplayName("200 — member sees group details and member list")
        void memberSeesGroup() throws Exception {
            Group group = persistGroup(alice, "Dev Team", bob);

            mockMvc.perform(get("/api/v1/groups/{id}", group.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(group.getId()))
                    .andExpect(jsonPath("$.name").value("Dev Team"))
                    .andExpect(jsonPath("$.memberCount").value(2));
        }

        @Test
        @DisplayName("403 — non-member cannot view group")
        void nonMemberForbidden() throws Exception {
            Group group = persistGroup(alice, "Secret Group", bob);

            mockMvc.perform(get("/api/v1/groups/{id}", group.getId())
                            .header("Authorization", charlieToken))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("404 — non-existent group returns 404")
        void notFound() throws Exception {
            mockMvc.perform(get("/api/v1/groups/{id}", "no-such-id")
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNotFound());
        }
    }


    @Nested
    @DisplayName("POST /api/groups/{id}/members/{userId} — add member")
    class AddMember {

        @Test
        @DisplayName("204 — admin adds a new member")
        void adminAdds() throws Exception {
            Group group = persistGroup(alice, "Team");

            mockMvc.perform(post("/api/v1/groups/{id}/members/{uid}", group.getId(), charlie.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNoContent());

            Group updated = groupRepository.findById(group.getId()).orElseThrow();
            assertThat(updated.getMembers()).anyMatch(u -> u.getId().equals(charlie.getId()));
        }

        @Test
        @DisplayName("403 — non-admin cannot add members")
        void nonAdminForbidden() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(post("/api/v1/groups/{id}/members/{uid}", group.getId(), charlie.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("401 — unauthenticated request rejected")
        void unauthenticated() throws Exception {
            Group group = persistGroup(alice, "Team");
            mockMvc.perform(post("/api/v1/groups/{id}/members/{uid}", group.getId(), bob.getId()))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("DELETE /api/groups/{id}/members/{userId} — remove member")
    class RemoveMember {

        @Test
        @DisplayName("204 — admin removes another member")
        void adminRemoves() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(delete("/api/v1/groups/{id}/members/{uid}", group.getId(), bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNoContent());

            Group updated = groupRepository.findById(group.getId()).orElseThrow();
            assertThat(updated.getMembers()).noneMatch(u -> u.getId().equals(bob.getId()));
        }

        @Test
        @DisplayName("204 — member can remove themselves (self-removal)")
        void selfRemoval() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(delete("/api/v1/groups/{id}/members/{uid}", group.getId(), bob.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("403 — non-admin cannot remove another member")
        void nonAdminForbidden() throws Exception {
            Group group = persistGroup(alice, "Team", bob, charlie);

            mockMvc.perform(delete("/api/v1/groups/{id}/members/{uid}", group.getId(), charlie.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isForbidden());
        }
    }


    @Nested
    @DisplayName("POST /api/groups/{id}/admins/{userId} — promote to admin")
    class PromoteAdmin {

        @Test
        @DisplayName("204 — owner promotes member to admin")
        void ownerPromotes() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(post("/api/v1/groups/{id}/admins/{uid}", group.getId(), bob.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isNoContent());

            Group updated = groupRepository.findById(group.getId()).orElseThrow();
            assertThat(updated.getMemberRoles().get(bob.getId()))
                    .isEqualTo(Group.GroupRole.ADMIN);
        }

        @Test
        @DisplayName("403 — non-admin cannot promote")
        void nonAdminForbidden() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(post("/api/v1/groups/{id}/admins/{uid}", group.getId(), alice.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isForbidden());
        }
    }


    @Nested
    @DisplayName("DELETE /api/groups/{id}/leave — leave group")
    class LeaveGroup {

        @Test
        @DisplayName("204 — member leaves successfully")
        void memberLeaves() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(delete("/api/v1/groups/{id}/leave", group.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isNoContent());

            Group updated = groupRepository.findById(group.getId()).orElseThrow();
            assertThat(updated.getMembers()).noneMatch(u -> u.getId().equals(bob.getId()));
        }

        @Test
        @DisplayName("403 — non-member cannot leave group they don't belong to")
        void nonMemberForbidden() throws Exception {
            Group group = persistGroup(alice, "Team", bob);

            mockMvc.perform(delete("/api/v1/groups/{id}/leave", group.getId())
                            .header("Authorization", charlieToken))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("401 — unauthenticated leave rejected")
        void unauthenticated() throws Exception {
            Group group = persistGroup(alice, "Team");
            mockMvc.perform(delete("/api/v1/groups/{id}/leave", group.getId()))
                    .andExpect(status().isUnauthorized());
        }
    }


    @Nested
    @DisplayName("POST /api/groups/{id}/invite-link — invite link generation")
    class InviteLink {

        @Test
        @DisplayName("200 — admin generates an invite link")
        void adminGenerates() throws Exception {
            Group group = persistGroup(alice, "Open Group");

            mockMvc.perform(post("/api/v1/groups/{id}/invite-link", group.getId())
                            .header("Authorization", aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.inviteLink").isNotEmpty())
                    .andExpect(jsonPath("$.inviteLinkExpiresAt").isNotEmpty());
        }

        @Test
        @DisplayName("403 — non-admin cannot generate invite link")
        void nonAdminForbidden() throws Exception {
            Group group = persistGroup(alice, "Open Group", bob);

            mockMvc.perform(post("/api/v1/groups/{id}/invite-link", group.getId())
                            .header("Authorization", bobToken))
                    .andExpect(status().isForbidden());
        }
    }


    @Nested
    @DisplayName("POST /api/groups/join/{code} — join via invite link")
    class JoinViaInvite {

        @Test
        @DisplayName("204 — user joins via valid invite code")
        void joinsSuccessfully() throws Exception {
            Group group = persistGroup(alice, "Public Group");
            group.setInviteLink("valid-code-xyz");
            group.setInviteLinkExpiresAt(java.time.Instant.now().plusSeconds(86_400));
            groupRepository.save(group);

            mockMvc.perform(post("/api/v1/groups/join/{code}", "valid-code-xyz")
                            .header("Authorization", charlieToken))
                    .andExpect(status().isNoContent());

            Group updated = groupRepository.findById(group.getId()).orElseThrow();
            assertThat(updated.getMembers()).anyMatch(u -> u.getId().equals(charlie.getId()));
        }

        @Test
        @DisplayName("404 — unknown invite code returns 404")
        void unknownCode() throws Exception {
            mockMvc.perform(post("/api/v1/groups/join/{code}", "no-such-code")
                            .header("Authorization", charlieToken))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("400 — joining with an expired invite code is rejected")
        void expiredCode() throws Exception {
            Group group = persistGroup(alice, "Expired Group");
            group.setInviteLink("expired-code");
            group.setInviteLinkExpiresAt(java.time.Instant.now().minusSeconds(1));
            groupRepository.save(group);

            mockMvc.perform(post("/api/v1/groups/join/{code}", "expired-code")
                            .header("Authorization", charlieToken))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("400 — joining a group you are already a member of is rejected")
        void alreadyMember() throws Exception {
            Group group = persistGroup(alice, "Group", bob);
            group.setInviteLink("member-code");
            group.setInviteLinkExpiresAt(java.time.Instant.now().plusSeconds(86_400));
            groupRepository.save(group);

            mockMvc.perform(post("/api/v1/groups/join/{code}", "member-code")
                            .header("Authorization", bobToken))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("401 — unauthenticated join rejected")
        void unauthenticated() throws Exception {
            mockMvc.perform(post("/api/v1/groups/join/{code}", "any-code"))
                    .andExpect(status().isUnauthorized());
        }
    }
}
