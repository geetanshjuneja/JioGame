package com.jiogame.db;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stores an expiring session token separately from the player's identity. */
@Document("player_sessions")
public record PlayerSession(
        @Id String id, String playerId,
        @Indexed(name = "expire_player_sessions", expireAfter = "0s") Instant expiresAt
) {}
