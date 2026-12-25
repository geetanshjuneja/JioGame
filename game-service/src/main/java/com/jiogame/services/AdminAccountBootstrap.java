package com.jiogame.services;

import com.jiogame.services.interfaces.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates the initial administrator from deployment configuration. */
@Component
class AdminAccountBootstrap implements ApplicationRunner {
    private final AuthService auth;
    private final String username;
    private final String password;

    AdminAccountBootstrap(AuthService auth, @Value("${JIOGAME_ADMIN_USERNAME:}") String username,
                          @Value("${JIOGAME_ADMIN_PASSWORD:}") String password) {
        this.auth = auth;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        if (!username.isEmpty() || !password.isEmpty()) {
            auth.provisionAdmin(username, password);
        }
    }
}
