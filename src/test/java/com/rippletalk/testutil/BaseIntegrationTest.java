package com.rippletalk.testutil;

import com.rippletalk.model.*;
import com.rippletalk.repository.*;
import com.rippletalk.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.UUID;

/**
 * Base class for all integration tests.
 *
 * Starts a real MySQL container (shared across all test classes via the
 * static field), wires MockMvc, and provides helpers to persist users/groups/
 * messages and mint valid JWT tokens.
 *
 * Override {@code extraSetup()} in subclasses for test-class-specific setup.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    // One container shared by the entire test suite — started once, reused
    @Container
    static final MySQLContainer<?> MYSQL =
            new MySQLContainer<>("mysql:8.0")
                    .withDatabaseName("rippledb_test")
                    .withUsername("testuser")
                    .withPassword("testpass");

    @DynamicPropertySource
    static void overrideDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",      MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }


    @Autowired protected MockMvc               mockMvc;
    @Autowired protected ObjectMapper          objectMapper;
    @Autowired protected JwtService            jwtService;
    @Autowired protected PasswordEncoder       passwordEncoder;
    @Autowired protected UserRepository        userRepository;
    @Autowired protected GroupRepository       groupRepository;
    @Autowired protected MessageRepository     messageRepository;
    @Autowired protected RefreshTokenRepository refreshTokenRepository;


    @BeforeEach
    final void wipeDatabase() {
        messageRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        groupRepository.deleteAll();
        userRepository.deleteAll();
        extraSetup();
    }

    /** Override in subclasses to add custom per-test setup. */
    protected void extraSetup() {}


    /** Persists a user with an encoded password (raw = "P@ssw0rd!"). */
    protected User persistUser(String username, String email) {
        User user = User.builder()
                .username(username)
                .email(email)
                .phoneNumber("+1" + Math.abs((username + email).hashCode() % 1_000_000_000L))
                .passwordHash(passwordEncoder.encode("P@ssw0rd!"))
                .displayName(username)
                .isActive(true)
                .build();
        return userRepository.save(user);
    }

    /** Returns a "Bearer ..." string ready for the Authorization header. */
    protected String bearerToken(User user) {
        return "Bearer " + jwtService.generateAccessToken(user);
    }

    /** One-liner: persist user and return token. */
    protected String persistAndGetToken(String username, String email) {
        return bearerToken(persistUser(username, email));
    }


    protected Group persistGroup(User owner, String name, User... members) {
        Group group = Group.builder()
                .name(name)
                .description("Integration test group")
                .createdBy(owner)
                .active(true)
                .build();
        group.getMembers().add(owner);
        group.getMemberRoles().put(owner.getId(), Group.GroupRole.OWNER);
        for (User m : members) {
            group.getMembers().add(m);
            group.getMemberRoles().put(m.getId(), Group.GroupRole.MEMBER);
        }
        return groupRepository.save(group);
    }


    protected Message persistPrivateMessage(User sender, User recipient, String content) {
        String convId = sender.getId().compareTo(recipient.getId()) < 0
                ? sender.getId() + "_" + recipient.getId()
                : recipient.getId() + "_" + sender.getId();
        return messageRepository.save(Message.builder()
                .sender(sender)
                .recipient(recipient)
                .conversationId(convId)
                .content(content)
                .messageType(Message.MessageType.TEXT)
                .status(Message.MessageStatus.SENT)
                .build());
    }

    protected Message persistGroupMessage(User sender, Group group, String content) {
        return messageRepository.save(Message.builder()
                .sender(sender)
                .group(group)
                .conversationId(group.getId())
                .content(content)
                .messageType(Message.MessageType.TEXT)
                .status(Message.MessageStatus.SENT)
                .build());
    }


    protected RefreshToken persistRefreshToken(User user) {
        return refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .token(UUID.randomUUID().toString())
                .expiresAt(Instant.now().plusSeconds(604_800))
                .createdAt(Instant.now())
                .revoked(false)
                .build());
    }


    protected String json(Object obj) throws Exception {
        return objectMapper.writeValueAsString(obj);
    }
}
