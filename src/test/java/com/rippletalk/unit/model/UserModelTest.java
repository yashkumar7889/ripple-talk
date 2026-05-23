package com.rippletalk.unit.model;

import com.rippletalk.model.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("User model — business logic")
class UserModelTest {


    @Nested
    @DisplayName("isLocked()")
    class IsLocked {

        @Test @DisplayName("false when lockedUntil is null")
        void notLocked_whenNull() {
            assertThat(User.builder().build().isLocked()).isFalse();
        }

        @Test @DisplayName("false when lockedUntil is in the past")
        void notLocked_whenPast() {
            User u = User.builder().lockedUntil(Instant.now().minusSeconds(1)).build();
            assertThat(u.isLocked()).isFalse();
        }

        @Test @DisplayName("true when lockedUntil is in the future")
        void locked_whenFuture() {
            User u = User.builder().lockedUntil(Instant.now().plusSeconds(900)).build();
            assertThat(u.isLocked()).isTrue();
        }
    }


    @Nested
    @DisplayName("incrementFailedAttempts()")
    class IncrementFailed {

        @Test @DisplayName("increments counter by 1")
        void incrementsByOne() {
            User u = User.builder().failedLoginAttempts(2).build();
            u.incrementFailedAttempts();
            assertThat(u.getFailedLoginAttempts()).isEqualTo(3);
        }

        @Test @DisplayName("no lock set before 5 failures")
        void noLockBefore5() {
            User u = User.builder().failedLoginAttempts(3).build();
            u.incrementFailedAttempts(); // 4th
            assertThat(u.getLockedUntil()).isNull();
        }

        @Test @DisplayName("lock set ~15 min in future on 5th failure")
        void lockOnFifth() {
            User u = User.builder().failedLoginAttempts(4).build();
            Instant before = Instant.now();
            u.incrementFailedAttempts();
            assertThat(u.getLockedUntil()).isAfter(before.plusSeconds(800));
            assertThat(u.getLockedUntil()).isBefore(before.plusSeconds(1000));
        }

        @Test @DisplayName("lock refreshed on each failure beyond 5")
        void lockRefreshedBeyond5() {
            User u = User.builder().failedLoginAttempts(6).build();
            u.incrementFailedAttempts();
            assertThat(u.isLocked()).isTrue();
        }
    }


    @Nested
    @DisplayName("resetFailedAttempts()")
    class ResetFailed {

        @Test @DisplayName("zeroes counter and clears lock")
        void resetsCounterAndLock() {
            User u = User.builder()
                    .failedLoginAttempts(5)
                    .lockedUntil(Instant.now().plusSeconds(900))
                    .build();
            u.resetFailedAttempts();
            assertThat(u.getFailedLoginAttempts()).isZero();
            assertThat(u.getLockedUntil()).isNull();
            assertThat(u.isLocked()).isFalse();
        }
    }


    @Test @DisplayName("default status is OFFLINE")
    void defaultStatus() {
        assertThat(User.builder().build().getStatus()).isEqualTo(User.UserStatus.OFFLINE);
    }

    @Test @DisplayName("default role contains ROLE_USER")
    void defaultRole() {
        assertThat(User.builder().build().getRoles()).contains(User.Role.ROLE_USER);
    }

    @Test @DisplayName("default isActive is true")
    void defaultActive() {
        assertThat(User.builder().build().isActive()).isTrue();
    }
}
