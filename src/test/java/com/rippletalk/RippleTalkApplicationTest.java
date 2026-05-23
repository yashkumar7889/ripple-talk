package com.rippletalk;

import com.rippletalk.testutil.BaseIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Application context — loads without errors")
class RippleTalkApplicationTest extends BaseIntegrationTest {

    @Test
    @DisplayName("Spring context starts and all repositories are available")
    void contextLoads() {
        assertThat(userRepository).isNotNull();
        assertThat(messageRepository).isNotNull();
        assertThat(groupRepository).isNotNull();
        assertThat(refreshTokenRepository).isNotNull();
    }
}
