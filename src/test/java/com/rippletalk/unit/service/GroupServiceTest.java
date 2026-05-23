package com.rippletalk.unit.service;

import com.rippletalk.dto.request.CreateGroupRequest;
import com.rippletalk.dto.response.GroupResponse;
import com.rippletalk.exception.ForbiddenException;
import com.rippletalk.exception.NotFoundException;
import com.rippletalk.model.Group;
import com.rippletalk.model.User;
import com.rippletalk.repository.GroupRepository;
import com.rippletalk.repository.UserRepository;
import com.rippletalk.service.GroupService;
import com.rippletalk.testutil.TestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("GroupService — member / admin / invite workflows")
class GroupServiceTest {

    @Mock private GroupRepository       groupRepo;
    @Mock private UserRepository        userRepo;
    @Mock private SimpMessagingTemplate broker;

    @InjectMocks private GroupService svc;

    @Captor private ArgumentCaptor<Group> groupCaptor;

    private User alice, bob, charlie;
    private Group group;

    @BeforeEach
    void setUp() {
        alice   = TestDataFactory.alice();
        bob     = TestDataFactory.bob();
        charlie = TestDataFactory.charlie();
        group   = TestDataFactory.groupWithMembers(alice, bob);
    }


    @Nested @DisplayName("createGroup()")
    class Create {

        @Test @DisplayName("creator becomes OWNER and is in member list")
        void creatorIsOwner() {
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.findAllById(any())).thenReturn(List.of());
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.createGroup(new CreateGroupRequest("G", null, null, null, false), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            Group saved = groupCaptor.getValue();
            assertThat(saved.getMemberRoles().get(alice.getId())).isEqualTo(Group.GroupRole.OWNER);
            assertThat(saved.getMembers()).contains(alice);
        }

        @Test @DisplayName("initial member IDs are added with MEMBER role")
        void initialMembersAdded() {
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.findAllById(List.of(bob.getId()))).thenReturn(List.of(bob));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.createGroup(new CreateGroupRequest("G", null, null, List.of(bob.getId()), false), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMemberRoles().get(bob.getId()))
                    .isEqualTo(Group.GroupRole.MEMBER);
        }

        @Test @DisplayName("throws NotFoundException for unknown creator")
        void unknownCreator() {
            when(userRepo.findByUsername("ghost")).thenReturn(Optional.empty());
            assertThatThrownBy(() -> svc.createGroup(
                    new CreateGroupRequest("G", null, null, null, false), "ghost"))
                    .isInstanceOf(NotFoundException.class);
        }
    }


    @Nested @DisplayName("getGroup()")
    class Get {

        @Test @DisplayName("returns response for a member")
        void memberGetsResponse() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            assertThat(svc.getGroup(group.getId(), "alice").getId()).isEqualTo(group.getId());
        }

        @Test @DisplayName("throws ForbiddenException for non-member")
        void nonMemberForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("charlie")).thenReturn(Optional.of(charlie));
            assertThatThrownBy(() -> svc.getGroup(group.getId(), "charlie"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("addMember()")
    class Add {

        @Test @DisplayName("admin adds new member successfully")
        void adminAdds() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.findById(charlie.getId())).thenReturn(Optional.of(charlie));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.addMember(group.getId(), charlie.getId(), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMembers()).contains(charlie);
        }

        @Test @DisplayName("throws ForbiddenException when requester is not admin")
        void nonAdminForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            assertThatThrownBy(() -> svc.addMember(group.getId(), charlie.getId(), "bob"))
                    .isInstanceOf(ForbiddenException.class)
                    .hasMessageContaining("Only admins");
        }

        @Test @DisplayName("throws when group is at capacity")
        void atCapacity() {
            group.setMaxMembers(2); // alice + bob already fill it
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(userRepo.findById(charlie.getId())).thenReturn(Optional.of(charlie));
            assertThatThrownBy(() -> svc.addMember(group.getId(), charlie.getId(), "alice"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("member limit");
        }
    }


    @Nested @DisplayName("removeMember()")
    class Remove {

        @Test @DisplayName("admin removes another member")
        void adminRemoves() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.removeMember(group.getId(), bob.getId(), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMembers())
                    .noneMatch(u -> u.getId().equals(bob.getId()));
        }

        @Test @DisplayName("member can remove themselves (self-removal)")
        void selfRemoval() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.removeMember(group.getId(), bob.getId(), "bob");
            verify(groupRepo).save(any());
        }

        @Test @DisplayName("throws ForbiddenException when non-admin tries to remove another")
        void nonAdminForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            assertThatThrownBy(() -> svc.removeMember(group.getId(), alice.getId(), "bob"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("promoteToAdmin()")
    class Promote {

        @Test @DisplayName("owner promotes member to ADMIN")
        void ownerPromotes() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.promoteToAdmin(group.getId(), bob.getId(), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMemberRoles().get(bob.getId()))
                    .isEqualTo(Group.GroupRole.ADMIN);
        }

        @Test @DisplayName("throws ForbiddenException when non-admin promotes")
        void nonAdminForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            assertThatThrownBy(() -> svc.promoteToAdmin(group.getId(), alice.getId(), "bob"))
                    .isInstanceOf(ForbiddenException.class);
        }

        @Test @DisplayName("throws NotFoundException when target is not a member")
        void targetNotMember() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            assertThatThrownBy(() -> svc.promoteToAdmin(group.getId(), charlie.getId(), "alice"))
                    .isInstanceOf(NotFoundException.class);
        }
    }


    @Nested @DisplayName("leaveGroup()")
    class Leave {

        @Test @DisplayName("member leaves and is removed from group")
        void memberLeaves() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.leaveGroup(group.getId(), "bob");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMembers())
                    .noneMatch(u -> u.getId().equals(bob.getId()));
        }

        @Test @DisplayName("ownership transfers to next member when owner leaves")
        void ownershipTransfers() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.leaveGroup(group.getId(), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMemberRoles().get(bob.getId()))
                    .isEqualTo(Group.GroupRole.OWNER);
        }

        @Test @DisplayName("group is deactivated when last member leaves")
        void deactivatedWhenEmpty() {
            Group solo = TestDataFactory.groupOwnedBy(alice);
            when(groupRepo.findById(solo.getId())).thenReturn(Optional.of(solo));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.leaveGroup(solo.getId(), "alice");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().isActive()).isFalse();
        }

        @Test @DisplayName("throws ForbiddenException when non-member tries to leave")
        void nonMemberForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("charlie")).thenReturn(Optional.of(charlie));
            assertThatThrownBy(() -> svc.leaveGroup(group.getId(), "charlie"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("generateInviteLink()")
    class InviteLink {

        @Test @DisplayName("admin generates link valid for 24 h")
        void adminGenerates() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            GroupResponse resp = svc.generateInviteLink(group.getId(), "alice");

            assertThat(resp.getInviteLink()).isNotBlank();
            assertThat(resp.getInviteLinkExpiresAt()).isAfter(Instant.now().plusSeconds(80_000));
        }

        @Test @DisplayName("throws ForbiddenException when non-admin generates link")
        void nonAdminForbidden() {
            when(groupRepo.findById(group.getId())).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("bob")).thenReturn(Optional.of(bob));
            assertThatThrownBy(() -> svc.generateInviteLink(group.getId(), "bob"))
                    .isInstanceOf(ForbiddenException.class);
        }
    }


    @Nested @DisplayName("joinViaInviteLink()")
    class JoinViaInvite {

        @BeforeEach
        void setup() {
            group.setInviteLink("code-123");
            group.setInviteLinkExpiresAt(Instant.now().plusSeconds(3_600));
        }

        @Test @DisplayName("new user joins via valid link")
        void joinsSuccessfully() {
            when(groupRepo.findByInviteLink("code-123")).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("charlie")).thenReturn(Optional.of(charlie));
            when(groupRepo.save(any())).thenAnswer(i -> i.getArgument(0));

            svc.joinViaInviteLink("code-123", "charlie");

            verify(groupRepo).save(groupCaptor.capture());
            assertThat(groupCaptor.getValue().getMembers()).contains(charlie);
            assertThat(groupCaptor.getValue().getMemberRoles().get(charlie.getId()))
                    .isEqualTo(Group.GroupRole.MEMBER);
        }

        @Test @DisplayName("throws for expired link")
        void expiredLink() {
            group.setInviteLinkExpiresAt(Instant.now().minusSeconds(1));
            when(groupRepo.findByInviteLink("code-123")).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("charlie")).thenReturn(Optional.of(charlie));
            assertThatThrownBy(() -> svc.joinViaInviteLink("code-123", "charlie"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("expired");
        }

        @Test @DisplayName("throws when user is already a member")
        void alreadyMember() {
            when(groupRepo.findByInviteLink("code-123")).thenReturn(Optional.of(group));
            when(userRepo.findByUsername("alice")).thenReturn(Optional.of(alice));
            assertThatThrownBy(() -> svc.joinViaInviteLink("code-123", "alice"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("already a member");
        }

        @Test @DisplayName("throws NotFoundException for unknown code")
        void unknownCode() {
            when(groupRepo.findByInviteLink("bad")).thenReturn(Optional.empty());
            assertThatThrownBy(() -> svc.joinViaInviteLink("bad", "charlie"))
                    .isInstanceOf(NotFoundException.class);
        }
    }
}
