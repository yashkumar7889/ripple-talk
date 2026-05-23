package com.rippletalk.service;

import com.rippletalk.dto.request.CreateGroupRequest;
import com.rippletalk.dto.response.GroupResponse;
import com.rippletalk.exception.ForbiddenException;
import com.rippletalk.exception.NotFoundException;
import com.rippletalk.model.Group;
import com.rippletalk.model.User;
import com.rippletalk.repository.GroupRepository;
import com.rippletalk.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class GroupService {

    private final GroupRepository       groupRepository;
    private final UserRepository        userRepository;
    private final SimpMessagingTemplate broker;

    @Transactional
    public GroupResponse createGroup(CreateGroupRequest req, String creatorUsername) {
        User creator = getByUsername(creatorUsername);

        Group group = Group.builder()
                .name(req.getName())
                .description(req.getDescription())
                .iconUrl(req.getIconUrl())
                .createdBy(creator)
                .messagesOnlyAdmins(req.isMessagesOnlyAdmins())
                .build();

        group.getMembers().add(creator);
        group.getMemberRoles().put(creator.getId(), Group.GroupRole.OWNER);

        if (req.getMemberIds() != null) {
            List<User> members = userRepository.findAllById(req.getMemberIds());
            members.forEach(u -> {
                group.getMembers().add(u);
                group.getMemberRoles().put(u.getId(), Group.GroupRole.MEMBER);
            });
        }

        groupRepository.save(group);
        log.info("Group '{}' created by {}", group.getName(), creatorUsername);
        return GroupResponse.from(group);
    }

    @Transactional(readOnly = true)
    public GroupResponse getGroup(String groupId, String requesterUsername) {
        Group group = getGroup(groupId);
        User  user  = getByUsername(requesterUsername);
        if (!group.isMember(user.getId()))
            throw new ForbiddenException("You are not a member of this group");
        return GroupResponse.from(group);
    }

    @Transactional
    public void addMember(String groupId, String userId, String requesterUsername) {
        Group group     = getGroup(groupId);
        User  requester = getByUsername(requesterUsername);
        User  newMember = getUser(userId);

        if (!group.isAdmin(requester.getId()))
            throw new ForbiddenException("Only admins can add members");
        if (group.getMembers().size() >= group.getMaxMembers())
            throw new IllegalArgumentException("Group has reached its member limit");

        group.getMembers().add(newMember);
        group.getMemberRoles().put(userId, Group.GroupRole.MEMBER);
        groupRepository.save(group);

        notifyGroup(groupId, "Member added: " + newMember.getUsername());
    }

    @Transactional
    public void removeMember(String groupId, String userId, String requesterUsername) {
        Group group     = getGroup(groupId);
        User  requester = getByUsername(requesterUsername);

        boolean selfRemoval = requester.getId().equals(userId);
        if (!selfRemoval && !group.isAdmin(requester.getId()))
            throw new ForbiddenException("Only admins can remove members");
        if (group.isOwner(userId) && !selfRemoval)
            throw new ForbiddenException("Cannot remove the group owner");

        group.getMembers().removeIf(u -> u.getId().equals(userId));
        group.getMemberRoles().remove(userId);
        groupRepository.save(group);
    }

    @Transactional
    public void promoteToAdmin(String groupId, String userId, String requesterUsername) {
        Group group     = getGroup(groupId);
        User  requester = getByUsername(requesterUsername);

        if (!group.isAdmin(requester.getId()))
            throw new ForbiddenException("Only admins can promote members");
        if (!group.isMember(userId))
            throw new NotFoundException("User is not a member of this group");

        group.getMemberRoles().put(userId, Group.GroupRole.ADMIN);
        groupRepository.save(group);
    }

    @Transactional
    public void leaveGroup(String groupId, String username) {
        Group group = getGroup(groupId);
        User  user  = getByUsername(username);
        String userId = user.getId();

        if (!group.isMember(userId))
            throw new ForbiddenException("You are not a member of this group");

        if (group.isOwner(userId)) {
            group.getMembers().stream()
                    .filter(u -> !u.getId().equals(userId))
                    .findFirst()
                    .ifPresent(newOwner -> {
                        group.getMemberRoles().put(newOwner.getId(), Group.GroupRole.OWNER);
                        log.info("Ownership of group {} transferred to {}", groupId, newOwner.getUsername());
                    });
        }

        group.getMembers().removeIf(u -> u.getId().equals(userId));
        group.getMemberRoles().remove(userId);

        if (group.getMembers().isEmpty()) group.setActive(false);

        groupRepository.save(group);
    }

    @Transactional
    public GroupResponse generateInviteLink(String groupId, String requesterUsername) {
        Group group     = getGroup(groupId);
        User  requester = getByUsername(requesterUsername);

        if (!group.isAdmin(requester.getId()))
            throw new ForbiddenException("Only admins can generate invite links");

        group.setInviteLink(UUID.randomUUID().toString().replace("-", ""));
        group.setInviteLinkExpiresAt(Instant.now().plusSeconds(86400)); // 24 h
        groupRepository.save(group);
        return GroupResponse.from(group);
    }

    @Transactional
    public void joinViaInviteLink(String inviteCode, String username) {
        Group group = groupRepository.findByInviteLink(inviteCode)
                .orElseThrow(() -> new NotFoundException("Invalid invite link"));
        User user   = getByUsername(username);

        if (group.getInviteLinkExpiresAt() != null
                && Instant.now().isAfter(group.getInviteLinkExpiresAt()))
            throw new IllegalArgumentException("Invite link has expired");
        if (group.isMember(user.getId()))
            throw new IllegalArgumentException("You are already a member of this group");
        if (group.getMembers().size() >= group.getMaxMembers())
            throw new IllegalArgumentException("Group is full");

        group.getMembers().add(user);
        group.getMemberRoles().put(user.getId(), Group.GroupRole.MEMBER);
        groupRepository.save(group);
    }


    private void notifyGroup(String groupId, String message) {
        broker.convertAndSend("/topic/group/" + groupId + "/events", message);
    }

    private Group getGroup(String id) {
        return groupRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Group not found: " + id));
    }

    private User getUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("User not found: " + id));
    }

    private User getByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new NotFoundException("User not found: " + username));
    }
}
