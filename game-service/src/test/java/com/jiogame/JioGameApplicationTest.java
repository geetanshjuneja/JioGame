package com.jiogame;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.SpringApplication;

class JioGameApplicationTest {
    @Test
    void forwardsArgumentsToSpringBoot() {
        String[] arguments = {"--server.port=0"};
        try (var boot = Mockito.mockStatic(SpringApplication.class)) {
            JioGameApplication.main(arguments);
            boot.verify(() -> SpringApplication.run(JioGameApplication.class, arguments));
        }
    }
}
