package com.rippletalk.testutil;

import com.rippletalk.model.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Central factory for in-memory domain objects used by unit tests.
 * These objects are NOT persisted; integration tests persist via repositories.
 */
public final class TestDataFactory {

    private TestDataFactory() {}


    public static User alice() {
        return user("alice", "alice@example.com");
    }

    public static User bob() {
        return user("bob", "bob@example.com");
    }

    public static User charlie() {
        return user("charlie", "charlie@example.com");
    }

    public static User adminUser() {
        User u = user("admin", "admin@example.com");
        u.getRoles().add(User.Role.ROLE_ADMIN);
        return u;
    }

    public static User user(String username, String email) {
        return User.builder()
                .id(UUID.randomUUID().toString())
                .username(username)
                .email(email)
                .phoneNumber("+1" + Math.abs(email.hashCode() % 1_000_000_000L))
                .passwordHash("$2a$12$hashedpassword")
                .displayName(username)
                .status(User.UserStatus.ONLINE)
                .isActive(true)
                .build();
    }

    public static User lockedUser() {
        User u = alice();
        u.setFailedLoginAttempts(5);
        u.setLockedUntil(Instant.now().plusSeconds(900));
        return u;
    }


    public static Group groupOwnedBy(User owner) {
        Group g = Group.builder()
                .id(UUID.randomUUID().toString())
                .name("Test Group")
                .description("A test group")
                .createdBy(owner)
                .active(true)
                .build();
        g.getMembers().add(owner);
        g.getMemberRoles().put(owner.getId(), Group.GroupRole.OWNER);
        return g;
    }

    public static Group groupWithMembers(User owner, User... members) {
        Group g = groupOwnedBy(owner);
        for (User m : members) {
            g.getMembers().add(m);
            g.getMemberRoles().put(m.getId(), Group.GroupRole.MEMBER);
        }
        return g;
    }

    public static Group adminOnlyGroup(User owner, User... members) {
        Group g = groupWithMembers(owner, members);
        g.setMessagesOnlyAdmins(true);
        return g;
    }

    public static Group groupWithInviteLink(User owner) {
        Group g = groupOwnedBy(owner);
        g.setInviteLink("test-invite-code-123");
        g.setInviteLinkExpiresAt(Instant.now().plusSeconds(86_400));
        return g;
    }


    public static Message privateMessage(User sender, User recipient) {
        return privateMessage(sender, recipient, "Hello!");
    }

    public static Message privateMessage(User sender, User recipient, String content) {
        String convId = conversationId(sender.getId(), recipient.getId());
        return Message.builder()
                .id(UUID.randomUUID().toString())
                .sender(sender)
                .recipient(recipient)
                .conversationId(convId)
                .content(content)
                .messageType(Message.MessageType.TEXT)
                .status(Message.MessageStatus.SENT)
                .build();
    }

    public static Message groupMessage(User sender, Group group) {
        return groupMessage(sender, group, "Hey group!");
    }

    public static Message groupMessage(User sender, Group group, String content) {
        return Message.builder()
                .id(UUID.randomUUID().toString())
                .sender(sender)
                .group(group)
                .conversationId(group.getId())
                .content(content)
                .messageType(Message.MessageType.TEXT)
                .status(Message.MessageStatus.SENT)
                .build();
    }

    public static Message deletedForEveryone(User sender, User recipient) {
        Message m = privateMessage(sender, recipient, "[This message was deleted]");
        m.setDeletedForEveryone(true);
        return m;
    }


    public static RefreshToken validRefreshToken(User user) {
        return RefreshToken.builder()
                .id(UUID.randomUUID().toString())
                .user(user)
                .token("valid-refresh-" + UUID.randomUUID())
                .expiresAt(Instant.now().plusSeconds(604_800))
                .createdAt(Instant.now())
                .revoked(false)
                .build();
    }

    public static RefreshToken expiredRefreshToken(User user) {
        return RefreshToken.builder()
                .id(UUID.randomUUID().toString())
                .user(user)
                .token("expired-refresh-" + UUID.randomUUID())
                .expiresAt(Instant.now().minusSeconds(3_600))
                .createdAt(Instant.now().minusSeconds(7_200))
                .revoked(false)
                .build();
    }

    public static RefreshToken revokedRefreshToken(User user) {
        RefreshToken rt = validRefreshToken(user);
        rt.setRevoked(true);
        return rt;
    }


    public static String conversationId(String id1, String id2) {
        return id1.compareTo(id2) < 0 ? id1 + "_" + id2 : id2 + "_" + id1;
    }
}
