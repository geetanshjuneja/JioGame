package com.jiogame.config;

import com.jiogame.controllers.ApiPaths;
import com.jiogame.filters.ApiAuthenticationFilter;
import com.jiogame.services.interfaces.AuthService;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

/** Registers session authentication for API traffic only. */
@Configuration(proxyBeanMethods = false)
class ApiAuthenticationConfiguration {
    @Bean
    FilterRegistrationBean<ApiAuthenticationFilter> apiAuthentication(AuthService auth, ObjectMapper json) {
        var registration = new FilterRegistrationBean<>(new ApiAuthenticationFilter(auth, json));
        registration.addUrlPatterns(ApiPaths.ROOT + "/*");
        return registration;
    }
}
