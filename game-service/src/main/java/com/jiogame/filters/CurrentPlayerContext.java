package com.jiogame.filters;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Holds the authenticated player on the thread handling the API request. */
public final class CurrentPlayerContext {
    static final String LOGIN_REQUIRED_MESSAGE = "Log in to play.";
    private static final ThreadLocal<CurrentPlayer> CURRENT = new ThreadLocal<>();

    private CurrentPlayerContext() {}

    static void set(String id, String username, boolean admin) {
        CURRENT.set(new CurrentPlayer(id, username, admin));
    }

    /** Returns the current identity, or {@code null} for an anonymous request. */
    public static CurrentPlayer current() {
        return CURRENT.get();
    }

    /** Returns the authenticated player's ID or rejects the request. */
    public static String requirePlayerId() {
        CurrentPlayer player = current();
        if (player == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, LOGIN_REQUIRED_MESSAGE);
        }
        return player.id();
    }

    /** Requires an authenticated administrator before accessing game definitions and answer keys. */
    public static void requireAdmin() {
        requirePlayerId();
        if (!current().admin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator access is required.");
        }
    }

    static void clear() {
        CURRENT.remove();
    }

    public record CurrentPlayer(String id, String username, boolean admin) {}
}
