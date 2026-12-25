package com.jiogame.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.jiogame.services.interfaces.AuthService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ApiAuthenticationConfigurationTest {
    @Test
    void registrationLimitsTheFilterToApiRoutes() {
        var registration = new ApiAuthenticationConfiguration()
                .apiAuthentication(mock(AuthService.class), JsonMapper.builder().build());

        assertThat(registration.getUrlPatterns()).containsExactly("/api/*");
    }
}
