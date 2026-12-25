package com.jiogame.db;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stores the player identity and credentials. Guest profiles have no password hash. */
@Document("players")
public record Player(
        @Id String id, String username, Instant createdAt,
        @Indexed(name = "unique_account_username", unique = true,
                partialFilter = "{ '" + Player.USERNAME_KEY + "': { '$type': 'string' } }")
        String usernameKey,
        String passwordHash, Boolean admin
) {
    public static final String USERNAME = "username";
    public static final String USERNAME_KEY = "usernameKey";
    public static final String PASSWORD_HASH = "passwordHash";
    public static final String CREATED_AT = "createdAt";

    public Player(String id, String username, Instant createdAt, String usernameKey, String passwordHash) {
        this(id, username, createdAt, usernameKey, passwordHash, false);
    }

    public boolean isAdmin() {
        return Boolean.TRUE.equals(admin);
    }
}
