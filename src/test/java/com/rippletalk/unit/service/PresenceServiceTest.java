package com.rippletalk.unit.service;

import com.rippletalk.model.User;
import com.rippletalk.repository.UserRepository;
import com.rippletalk.service.PresenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PresenceService — Redis and broadcast behaviour")
class PresenceServiceTest {

    @Mock private RedisTemplate<String, Object>  redis;
    @Mock private SimpMessagingTemplate          broker;
    @Mock private UserRepository                 userRepo;
    @Mock private ValueOperations<String, Object> valueOps;

    @InjectMocks private PresenceService svc;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);
    }


    @Nested @DisplayName("isOnline()")
    class IsOnline {

        @Test @DisplayName("true when Redis holds ONLINE")
        void trueForOnline() {
            when(valueOps.get("presence:u1")).thenReturn("ONLINE");
            assertThat(svc.isOnline("u1")).isTrue();
        }

        @Test @DisplayName("false when Redis key absent")
        void falseWhenAbsent() {
            when(valueOps.get("presence:u1")).thenReturn(null);
            assertThat(svc.isOnline("u1")).isFalse();
        }

        @Test @DisplayName("false when status is OFFLINE")
        void falseForOffline() {
            when(valueOps.get("presence:u1")).thenReturn("OFFLINE");
            assertThat(svc.isOnline("u1")).isFalse();
        }

        @Test @DisplayName("true when status is AWAY (still reachable)")
        void trueForAway() {
            when(valueOps.get("presence:u1")).thenReturn("AWAY");
            assertThat(svc.isOnline("u1")).isTrue();
        }

        @Test @DisplayName("true when status is BUSY")
        void trueForBusy() {
            when(valueOps.get("presence:u1")).thenReturn("BUSY");
            assertThat(svc.isOnline("u1")).isTrue();
        }
    }


    @Nested @DisplayName("getStatus()")
    class GetStatus {

        @Test @DisplayName("returns OFFLINE when key missing")
        void offlineForMissing() {
            when(valueOps.get(anyString())).thenReturn(null);
            assertThat(svc.getStatus("u1")).isEqualTo(User.UserStatus.OFFLINE);
        }

        @Test @DisplayName("parses ONLINE correctly")
        void parsesOnline() {
            when(valueOps.get("presence:u1")).thenReturn("ONLINE");
            assertThat(svc.getStatus("u1")).isEqualTo(User.UserStatus.ONLINE);
        }

        @Test @DisplayName("returns OFFLINE for garbage value")
        void offlineForGarbage() {
            when(valueOps.get("presence:u1")).thenReturn("NOT_A_STATUS");
            assertThat(svc.getStatus("u1")).isEqualTo(User.UserStatus.OFFLINE);
        }
    }


    @Nested @DisplayName("updatePresence()")
    class UpdatePresence {

        @Test @DisplayName("writes status to Redis with TTL and broadcasts to topic")
        void writesAndBroadcasts() {
            svc.updatePresence("u2", "AWAY");
            verify(valueOps).set(eq("presence:u2"), eq("AWAY"), any(Duration.class));
            verify(broker).convertAndSend(eq("/topic/presence/u2"),
                    any(PresenceService.PresenceEvent.class));
        }

        @Test @DisplayName("defaults to ONLINE for unrecognised status string")
        void defaultsToOnline() {
            svc.updatePresence("u3", "INVISIBLE");
            verify(valueOps).set(eq("presence:u3"), eq("ONLINE"), any(Duration.class));
        }

        @Test @DisplayName("status lookup is case-insensitive")
        void caseInsensitive() {
            svc.updatePresence("u4", "busy");
            verify(valueOps).set(eq("presence:u4"), eq("BUSY"), any(Duration.class));
        }
    }
}
