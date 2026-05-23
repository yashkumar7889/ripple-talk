package com.rippletalk.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Entity
@Table(name = "`groups`")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Group {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "icon_url")
    private String iconUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @ManyToMany
    @JoinTable(
        name = "group_members",
        joinColumns        = @JoinColumn(name = "group_id"),
        inverseJoinColumns = @JoinColumn(name = "user_id")
    )
    @Builder.Default
    private Set<User> members = new HashSet<>();

    @ElementCollection
    @CollectionTable(
        name = "group_member_roles",
        joinColumns = @JoinColumn(name = "group_id")
    )
    @MapKeyColumn(name = "user_id")
    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    @Builder.Default
    private Map<String, GroupRole> memberRoles = new HashMap<>();

    @Column(name = "max_members")
    @Builder.Default
    private int maxMembers = 256;

    @Column(name = "is_active")
    @Builder.Default
    private boolean active = true;

    @Column(name = "invite_link", unique = true)
    private String inviteLink;

    @Column(name = "invite_link_expires_at")
    private Instant inviteLinkExpiresAt;

    @Column(name = "messages_only_admins")
    @Builder.Default
    private boolean messagesOnlyAdmins = false;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;


    public enum GroupRole { OWNER, ADMIN, MEMBER }


    public boolean isMember(String userId) {
        return members.stream().anyMatch(u -> u.getId().equals(userId));
    }

    public boolean isAdmin(String userId) {
        GroupRole role = memberRoles.get(userId);
        return role == GroupRole.ADMIN || role == GroupRole.OWNER;
    }

    public boolean isOwner(String userId) {
        return memberRoles.get(userId) == GroupRole.OWNER;
    }
}
