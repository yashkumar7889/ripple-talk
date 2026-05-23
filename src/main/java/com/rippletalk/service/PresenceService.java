package com.rippletalk.service;

import com.rippletalk.model.User;
import com.rippletalk.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class PresenceService {

    private static final String   PREFIX = "presence:";
    private static final Duration TTL    = Duration.ofMinutes(5);

    private final RedisTemplate<String, Object> redis;
    private final SimpMessagingTemplate         broker;
    private final UserRepository                userRepository;

    @EventListener
    public void onConnect(SessionConnectedEvent event) {
        resolveUsername(event.getMessage()).ifPresent(username ->
            userRepository.findByUsername(username).ifPresent(user -> {
                setPresence(user.getId(), User.UserStatus.ONLINE);
                broadcast(user.getId(), User.UserStatus.ONLINE);
                log.info("WS connected: {}", username);
            })
        );
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        resolveUsername(event.getMessage()).ifPresent(username ->
            userRepository.findByUsername(username).ifPresent(user -> {
                redis.delete(PREFIX + user.getId());
                broadcast(user.getId(), User.UserStatus.OFFLINE);
                user.setStatus(User.UserStatus.OFFLINE);
                user.setLastSeen(Instant.now());
                userRepository.save(user);
                log.info("WS disconnected: {}", username);
            })
        );
    }

    public void updatePresence(String userId, String rawStatus) {
        User.UserStatus status;
        try {
            status = User.UserStatus.valueOf(rawStatus.toUpperCase());
        } catch (IllegalArgumentException e) {
            status = User.UserStatus.ONLINE;
        }
        setPresence(userId, status);
        broadcast(userId, status);
    }

    public boolean isOnline(String userId) {
        Object val = redis.opsForValue().get(PREFIX + userId);
        return val != null && !User.UserStatus.OFFLINE.name().equals(val.toString());
    }

    public User.UserStatus getStatus(String userId) {
        Object val = redis.opsForValue().get(PREFIX + userId);
        if (val == null) return User.UserStatus.OFFLINE;
        try {
            return User.UserStatus.valueOf(val.toString());
        } catch (Exception e) {
            return User.UserStatus.OFFLINE;
        }
    }

    @Scheduled(fixedDelay = 120_000)
    public void refreshTtl() {
        Set<String> keys = redis.keys(PREFIX + "*");
        if (keys != null) keys.forEach(k -> redis.expire(k, TTL));
    }

    private void setPresence(String userId, User.UserStatus status) {
        redis.opsForValue().set(PREFIX + userId, status.name(), TTL);
    }

    private void broadcast(String userId, User.UserStatus status) {
        broker.convertAndSend("/topic/presence/" + userId,
                new PresenceEvent(userId, status.name(), Instant.now()));
    }

    private Optional<String> resolveUsername(org.springframework.messaging.Message<?> message) {
        StompHeaderAccessor sha = StompHeaderAccessor.wrap(message);
        return sha.getUser() != null
                ? Optional.of(sha.getUser().getName())
                : Optional.empty();
    }

    public record PresenceEvent(String userId, String status, Instant timestamp) {}
}
