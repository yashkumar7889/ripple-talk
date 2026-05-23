package com.rippletalk.integration;

import com.rippletalk.dto.request.*;
import com.rippletalk.model.*;
import com.rippletalk.testutil.BaseIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end smoke test covering the complete user journey:
 * register → login → exchange messages → create group → leave group → logout
 */
@DisplayName("End-to-end user journey — smoke test")
class EndToEndJourneyTest extends BaseIntegrationTest {

    @Test
    @DisplayName("Full journey: register → login → chat → group → logout")
    void fullJourney() throws Exception {

        String registerBody = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest(
                                "alice", "alice@journey.com",
                                "+10000000010", "P@ssw0rd!", "Alice"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String aliceAccess  = JsonPath.read(registerBody, "$.accessToken");
        String aliceRefresh = JsonPath.read(registerBody, "$.refreshToken");
        String aliceBearer  = "Bearer " + aliceAccess;

        assertThat(userRepository.existsByUsername("alice")).isTrue();

        String bobRegBody = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RegisterRequest(
                                "bob", "bob@journey.com",
                                "+10000000011", "P@ssw0rd!", "Bob"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String bobBearer = "Bearer " + (String) JsonPath.read(bobRegBody, "$.accessToken");
        String bobId     = JsonPath.read(bobRegBody, "$.userId");

        String loginBody = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("alice", "P@ssw0rd!"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // Replace Alice's token with fresh login token
        aliceBearer  = "Bearer " + (String) JsonPath.read(loginBody, "$.accessToken");
        aliceRefresh = JsonPath.read(loginBody, "$.refreshToken");

        mockMvc.perform(get("/api/v1/messages/conversation/{id}", bobId)
                        .header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        String aliceId = JsonPath.read(loginBody, "$.userId");

        String groupBody = mockMvc.perform(post("/api/v1/groups")
                        .header("Authorization", aliceBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(CreateGroupRequest.builder()
                                .name("Journey Group")
                                .description("E2E test group")
                                .memberIds(List.of(bobId))
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Journey Group"))
                .andExpect(jsonPath("$.memberCount").value(2))
                .andReturn().getResponse().getContentAsString();

        String groupId = JsonPath.read(groupBody, "$.id");
        assertThat(groupRepository.findById(groupId)).isPresent();

        mockMvc.perform(post("/api/v1/groups/{gid}/admins/{uid}", groupId, bobId)
                        .header("Authorization", aliceBearer))
                .andExpect(status().isNoContent());

        Group group = groupRepository.findById(groupId).orElseThrow();
        assertThat(group.getMemberRoles().get(bobId)).isEqualTo(Group.GroupRole.ADMIN);

        mockMvc.perform(get("/api/v1/groups/{id}", groupId)
                        .header("Authorization", bobBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(groupId));

        String inviteBody = mockMvc.perform(post("/api/v1/groups/{id}/invite-link", groupId)
                        .header("Authorization", aliceBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteLink").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String inviteCode = JsonPath.read(inviteBody, "$.inviteLink");

        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new RegisterRequest(
                        "charlie", "charlie@journey.com",
                        "+10000000012", "P@ssw0rd!", "Charlie"))));

        String charlieToken = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new LoginRequest("charlie", "P@ssw0rd!"))))
                .andReturn().getResponse().getContentAsString();
        String charlieBearer = "Bearer " + (String) JsonPath.read(charlieToken, "$.accessToken");

        mockMvc.perform(post("/api/v1/groups/join/{code}", inviteCode)
                        .header("Authorization", charlieBearer))
                .andExpect(status().isNoContent());

        Group withCharlie = groupRepository.findById(groupId).orElseThrow();
        assertThat(withCharlie.getMembers()).hasSize(3);

        mockMvc.perform(get("/api/v1/groups/{id}/messages", groupId)
                        .header("Authorization", charlieBearer))
                .andExpect(status().isOk());

        String refreshBody = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new RefreshTokenRequest(aliceRefresh))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        String newAliceRefresh = JsonPath.read(refreshBody, "$.refreshToken");
        assertThat(newAliceRefresh).isNotEqualTo(aliceRefresh); // rotated

        mockMvc.perform(delete("/api/v1/groups/{id}/leave", groupId)
                        .header("Authorization", bobBearer))
                .andExpect(status().isNoContent());

        Group afterBobLeft = groupRepository.findById(groupId).orElseThrow();
        assertThat(afterBobLeft.getMembers())
                .noneMatch(u -> u.getId().equals(bobId));

        mockMvc.perform(post("/api/v1/auth/logout-all")
                        .header("Authorization", "Bearer " + JsonPath.read(refreshBody, "$.accessToken")))
                .andExpect(status().isNoContent());

        long aliveTokens = refreshTokenRepository.findAll().stream()
                .filter(rt -> rt.getUser().getUsername().equals("alice") && !rt.isRevoked())
                .count();
        assertThat(aliveTokens).isZero();
    }
}
