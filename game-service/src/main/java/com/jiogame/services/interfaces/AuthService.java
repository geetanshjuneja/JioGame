package com.jiogame.services.interfaces;

import com.jiogame.db.Player;
import java.time.Duration;

/** Authenticates players and manages accounts and sessions. */
public interface AuthService {
    String SESSION_COOKIE = "jiogame_session";
    Duration SESSION_DURATION = Duration.ofDays(30);

    /** Returns the player for an unexpired session, or {@code null} if the token is invalid or expired. */
    Player findSignedInPlayer(String token);

    /** Resolves an unexpired cookie from the username-only flow for account upgrades. */
    Player findLegacyPlayer(String token);

    /** Registers a username or upgrades a guest in place so existing attempts keep their owner. */
    SignedIn register(String username, String password, String priorToken, boolean alreadySignedIn);

    /** Provisions the configured admin if its username is available. */
    void provisionAdmin(String username, String password);

    /** Verifies credentials and replaces the session associated with the incoming cookie. */
    SignedIn login(String username, String password, String priorToken);

    /** Removes the session for a valid token. Repeated calls are safe. */
    void revoke(String token);

    record SignedIn(String username, String token, boolean admin) {}
}
