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
                partialFilter = "{ 'usernameKey': { '$type': 'string' } }")
        String usernameKey,
        String passwordHash
) {}
