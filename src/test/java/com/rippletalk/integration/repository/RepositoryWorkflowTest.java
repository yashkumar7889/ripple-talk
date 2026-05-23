package com.rippletalk.integration.repository;

import com.rippletalk.model.*;
import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Repository layer — JPQL queries and custom methods")
class RepositoryWorkflowTest extends BaseIntegrationTest {

    private User alice;
    private User bob;

    @Override
    protected void extraSetup() {
        alice = persistUser("alice", "alice@example.com");
        bob   = persistUser("bob",   "bob@example.com");
    }


    @Nested
    @DisplayName("UserRepository")
    class UserRepo {

        @Test
        @DisplayName("findByUsername returns user for known username")
        void findByUsername() {
            assertThat(userRepository.findByUsername("alice")).isPresent()
                    .get().extracting(User::getEmail).isEqualTo("alice@example.com");
        }

        @Test
        @DisplayName("findByUsername returns empty for unknown username")
        void findByUsernameUnknown() {
            assertThat(userRepository.findByUsername("ghost")).isEmpty();
        }

        @Test
        @DisplayName("findByEmail returns user for known email")
        void findByEmail() {
            assertThat(userRepository.findByEmail("alice@example.com")).isPresent();
        }

        @Test
        @DisplayName("findByEmailOrUsername resolves by username")
        void findByEmailOrUsernameViaUsername() {
            assertThat(userRepository.findByEmailOrUsername("alice")).isPresent();
        }

        @Test
        @DisplayName("findByEmailOrUsername resolves by email")
        void findByEmailOrUsernameViaEmail() {
            assertThat(userRepository.findByEmailOrUsername("alice@example.com")).isPresent();
        }

        @Test
        @DisplayName("existsByEmail returns true for duplicate email")
        void existsByEmail() {
            assertThat(userRepository.existsByEmail("alice@example.com")).isTrue();
            assertThat(userRepository.existsByEmail("nobody@example.com")).isFalse();
        }

        @Test
        @DisplayName("existsByUsername returns true for duplicate username")
        void existsByUsername() {
            assertThat(userRepository.existsByUsername("alice")).isTrue();
            assertThat(userRepository.existsByUsername("ghost")).isFalse();
        }
    }


    @Nested
    @DisplayName("MessageRepository")
    class MsgRepo {

        @Test
        @DisplayName("findByConversationIdAndDeletedFalse returns only non-deleted messages")
        void excludesDeletedMessages() {
            String convId = alice.getId().compareTo(bob.getId()) < 0
                    ? alice.getId() + "_" + bob.getId()
                    : bob.getId() + "_" + alice.getId();

            persistPrivateMessage(alice, bob, "Visible 1");
            persistPrivateMessage(alice, bob, "Visible 2");
            Message deleted = persistPrivateMessage(alice, bob, "Deleted");
            deleted.setDeleted(true);
            messageRepository.save(deleted);

            Page<Message> page = messageRepository
                    .findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(
                            convId, PageRequest.of(0, 10));

            assertThat(page.getTotalElements()).isEqualTo(2);
            assertThat(page.getContent())
                    .extracting(Message::getContent)
                    .doesNotContain("Deleted");
        }

        @Test
        @DisplayName("findByConversationIdAndDeletedFalse returns newest first")
        void newestFirst() throws InterruptedException {
            persistPrivateMessage(alice, bob, "First");
            Thread.sleep(20);
            persistPrivateMessage(alice, bob, "Second");

            String convId = alice.getId().compareTo(bob.getId()) < 0
                    ? alice.getId() + "_" + bob.getId()
                    : bob.getId() + "_" + alice.getId();

            Page<Message> page = messageRepository
                    .findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(
                            convId, PageRequest.of(0, 10));

            assertThat(page.getContent().get(0).getContent()).isEqualTo("Second");
        }

        @Test
        @DisplayName("countUnread counts messages from other sender with status != READ")
        void countUnread() {
            String convId = alice.getId().compareTo(bob.getId()) < 0
                    ? alice.getId() + "_" + bob.getId()
                    : bob.getId() + "_" + alice.getId();

            // Bob sends 3 messages to Alice (unread from Alice's perspective)
            for (int i = 0; i < 3; i++) {
                persistPrivateMessage(bob, alice, "Unread " + i);
            }
            // Alice sends 1 (doesn't count as unread for Alice)
            persistPrivateMessage(alice, bob, "Mine");

            long unread = messageRepository.countUnread(convId, alice.getId());
            assertThat(unread).isEqualTo(3);
        }

        @Test
        @DisplayName("countUnread returns 0 when all messages are READ")
        void countUnreadZeroWhenAllRead() {
            String convId = alice.getId().compareTo(bob.getId()) < 0
                    ? alice.getId() + "_" + bob.getId()
                    : bob.getId() + "_" + alice.getId();

            Message msg = persistPrivateMessage(bob, alice, "Read already");
            msg.setStatus(Message.MessageStatus.READ);
            messageRepository.save(msg);

            long unread = messageRepository.countUnread(convId, alice.getId());
            assertThat(unread).isZero();
        }
    }


    @Nested
    @DisplayName("GroupRepository")
    class GrpRepo {

        @Test
        @DisplayName("findByInviteLink returns group for known code")
        void findByInviteLink() {
            Group group = persistGroup(alice, "Public Group");
            group.setInviteLink("unique-invite-xyz");
            group.setInviteLinkExpiresAt(Instant.now().plusSeconds(86_400));
            groupRepository.save(group);

            assertThat(groupRepository.findByInviteLink("unique-invite-xyz")).isPresent();
        }

        @Test
        @DisplayName("findByInviteLink returns empty for unknown code")
        void findByInviteLinkUnknown() {
            assertThat(groupRepository.findByInviteLink("no-such-code")).isEmpty();
        }

        @Test
        @DisplayName("Group is saved with correct member roles")
        void memberRolesPersisted() {
            Group group = persistGroup(alice, "Roles Group", bob);
            Group loaded = groupRepository.findById(group.getId()).orElseThrow();

            assertThat(loaded.getMemberRoles().get(alice.getId()))
                    .isEqualTo(Group.GroupRole.OWNER);
            assertThat(loaded.getMemberRoles().get(bob.getId()))
                    .isEqualTo(Group.GroupRole.MEMBER);
        }
    }


    @Nested
    @DisplayName("RefreshTokenRepository")
    class RtRepo {

        @Test
        @DisplayName("findByToken returns token for known value")
        void findByToken() {
            RefreshToken rt = persistRefreshToken(alice);
            assertThat(refreshTokenRepository.findByToken(rt.getToken())).isPresent();
        }

        @Test
        @DisplayName("findByToken returns empty for unknown value")
        void findByTokenUnknown() {
            assertThat(refreshTokenRepository.findByToken("does-not-exist")).isEmpty();
        }

        @Test
        @DisplayName("revokeAllByUserId marks all user tokens as revoked")
        void revokeAll() {
            for (int i = 0; i < 3; i++) persistRefreshToken(alice);
            persistRefreshToken(bob); // should NOT be affected

            refreshTokenRepository.revokeAllByUserId(alice.getId());

            long aliceRevoked = refreshTokenRepository.findAll().stream()
                    .filter(rt -> rt.getUser().getId().equals(alice.getId()))
                    .filter(RefreshToken::isRevoked)
                    .count();
            long bobRevoked = refreshTokenRepository.findAll().stream()
                    .filter(rt -> rt.getUser().getId().equals(bob.getId()))
                    .filter(RefreshToken::isRevoked)
                    .count();

            assertThat(aliceRevoked).isEqualTo(3);
            assertThat(bobRevoked).isZero();
        }

        @Test
        @DisplayName("deleteExpiredAndRevoked removes stale tokens only")
        void deleteExpiredAndRevoked() {
            // Valid token — should survive
            RefreshToken valid = persistRefreshToken(alice);

            // Expired token
            RefreshToken expired = RefreshToken.builder()
                    .user(alice).token("expired-rt")
                    .expiresAt(Instant.now().minusSeconds(1))
                    .createdAt(Instant.now().minusSeconds(7200))
                    .revoked(false).build();
            refreshTokenRepository.save(expired);

            // Revoked token
            RefreshToken revoked = RefreshToken.builder()
                    .user(alice).token("revoked-rt")
                    .expiresAt(Instant.now().plusSeconds(86400))
                    .createdAt(Instant.now())
                    .revoked(true).build();
            refreshTokenRepository.save(revoked);

            refreshTokenRepository.deleteExpiredAndRevoked();

            assertThat(refreshTokenRepository.findByToken(valid.getToken())).isPresent();
            assertThat(refreshTokenRepository.findByToken("expired-rt")).isEmpty();
            assertThat(refreshTokenRepository.findByToken("revoked-rt")).isEmpty();
        }

        @Test
        @DisplayName("isExpired() returns true for past expiry, false for future")
        void isExpiredLogic() {
            RefreshToken live    = persistRefreshToken(alice);
            RefreshToken expired = RefreshToken.builder()
                    .user(alice).token("exp")
                    .expiresAt(Instant.now().minusSeconds(1))
                    .createdAt(Instant.now().minusSeconds(7200))
                    .revoked(false).build();
            refreshTokenRepository.save(expired);

            assertThat(live.isExpired()).isFalse();
            assertThat(expired.isExpired()).isTrue();
        }
    }
}
