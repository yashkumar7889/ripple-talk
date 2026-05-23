package com.rippletalk.dto.response;

import com.rippletalk.model.Group;
import lombok.*;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class GroupResponse {

    private String  id;
    private String  name;
    private String  description;
    private String  iconUrl;
    private String  createdById;
    private String  createdByUsername;
    private int     memberCount;
    private int     maxMembers;
    private boolean active;
    private boolean messagesOnlyAdmins;
    private String  inviteLink;
    private Instant inviteLinkExpiresAt;
    private Instant createdAt;
    private Instant updatedAt;

    private Map<String, String> memberRoles;

    private Set<MemberInfo> members;

    @Data @AllArgsConstructor
    public static class MemberInfo {
        private String id;
        private String username;
        private String displayName;
        private String profilePictureUrl;
        private String role;
    }

    public static GroupResponse from(Group g) {
        return GroupResponse.builder()
                .id(g.getId())
                .name(g.getName())
                .description(g.getDescription())
                .iconUrl(g.getIconUrl())
                .createdById(g.getCreatedBy().getId())
                .createdByUsername(g.getCreatedBy().getUsername())
                .memberCount(g.getMembers().size())
                .maxMembers(g.getMaxMembers())
                .active(g.isActive())
                .messagesOnlyAdmins(g.isMessagesOnlyAdmins())
                .inviteLink(g.getInviteLink())
                .inviteLinkExpiresAt(g.getInviteLinkExpiresAt())
                .createdAt(g.getCreatedAt())
                .updatedAt(g.getUpdatedAt())
                .memberRoles(g.getMemberRoles().entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().name())))
                .members(g.getMembers().stream()
                        .map(u -> new MemberInfo(
                                u.getId(),
                                u.getUsername(),
                                u.getDisplayName(),
                                u.getProfilePictureUrl(),
                                g.getMemberRoles().getOrDefault(u.getId(),
                                        Group.GroupRole.MEMBER).name()
                        ))
                        .collect(Collectors.toSet()))
                .build();
    }
}
