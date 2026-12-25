package com.jiogame.services;

import com.jiogame.db.MongoFields;
import com.jiogame.db.Player;
import com.jiogame.db.PlayerSession;
import com.jiogame.services.interfaces.AuthService;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Manages player credentials, guest account upgrades, and expiring sessions. */
@Service
class AuthServiceImpl implements AuthService {
    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_LENGTH = 128;
    private final MongoTemplate mongo;
    private final Pbkdf2PasswordEncoder passwords = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private final String dummyHash = passwords.encode(UUID.randomUUID().toString());

    AuthServiceImpl(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public Player findSignedInPlayer(String token) {
        if (!validToken(token)) {
            return null;
        }
        var session = mongo.findById(token, PlayerSession.class);
        if (session == null || !session.expiresAt().isAfter(Instant.now())) {
            return null;
        }
        return mongo.findById(session.playerId(), Player.class);
    }

    @Override
    public Player findLegacyPlayer(String token) {
        if (!validToken(token)) {
            return null;
        }
        return mongo.findOne(legacyPlayer(token)
                .addCriteria(Criteria.where(Player.CREATED_AT).gt(Instant.now().minus(SESSION_DURATION))), Player.class);
    }

    @Override
    public SignedIn register(String username, String password, String priorToken, boolean alreadySignedIn) {
        String name = username == null ? "" : username.strip();
        if (!validUsername(name)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use 2–24 letters, numbers, underscores, or hyphens for your username.");
        }
        if (!validPasswordLength(password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a password with 12–128 characters.");
        }
        if (alreadySignedIn) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Log out before creating a new account.");
        }

        String key = name.toLowerCase(Locale.ROOT);
        Player guest = findLegacyPlayer(priorToken);
        String hash = passwords.encode(password);
        Player player;
        try {
            if (guest == null) {
                player = mongo.insert(new Player(UUID.randomUUID().toString(), name, Instant.now(), key, hash));
            } else {
                Update upgrade = new Update().set(Player.USERNAME, name).set(Player.USERNAME_KEY, key)
                        .set(Player.PASSWORD_HASH, hash);
                player = mongo.findAndModify(legacyPlayer(guest.id()), upgrade,
                        FindAndModifyOptions.options().returnNew(true), Player.class);
                if (player == null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "This account has changed. Log in to continue.");
                }
            }
        } catch (DuplicateKeyException ignored) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That username is taken.");
        }
        return issueSession(player);
    }

    @Override
    public void provisionAdmin(String username, String password) {
        String name = username.strip();
        if (!validUsername(name) || !validPasswordLength(password)) {
            throw new IllegalStateException("Set a valid JIOGAME_ADMIN_USERNAME and a 12–128 character JIOGAME_ADMIN_PASSWORD.");
        }

        String key = name.toLowerCase(Locale.ROOT);
        Query account = Query.query(Criteria.where(Player.USERNAME_KEY).is(key));
        Player player = mongo.findOne(account, Player.class);
        if (player == null) {
            try {
                mongo.insert(new Player(UUID.randomUUID().toString(), name, Instant.now(), key,
                        passwords.encode(password), true));
                return;
            } catch (DuplicateKeyException concurrentRegistration) {
                player = mongo.findOne(account, Player.class);
            }
        }
        if (player == null || !player.isAdmin()) {
            throw new IllegalStateException("JIOGAME_ADMIN_USERNAME belongs to an existing player. Choose a different username.");
        }
    }

    @Override
    public SignedIn login(String username, String password, String priorToken) {
        String name = username == null ? "" : username.strip();
        if (!validUsername(name) || !validPasswordLength(password)) {
            throw invalidCredentials();
        }

        Player player = mongo.findOne(Query.query(Criteria.where(Player.USERNAME_KEY).is(name.toLowerCase(Locale.ROOT))),
                Player.class);
        boolean matches = passwords.matches(password, player == null ? dummyHash : player.passwordHash());
        if (!matches || player == null) {
            throw invalidCredentials();
        }
        revoke(priorToken);
        return issueSession(player);
    }

    @Override
    public void revoke(String token) {
        if (validToken(token)) {
            mongo.remove(Query.query(Criteria.where(MongoFields.ID).is(token)), PlayerSession.class);
        }
    }

    private SignedIn issueSession(Player player) {
        String token = UUID.randomUUID().toString();
        mongo.insert(new PlayerSession(token, player.id(), Instant.now().plus(SESSION_DURATION)));
        return new SignedIn(player.username(), token, player.isAdmin());
    }

    private Query legacyPlayer(String token) {
        return Query.query(Criteria.where(MongoFields.ID).is(token).and(Player.PASSWORD_HASH).exists(false));
    }

    private boolean validToken(String token) {
        return token != null && token.matches("[a-f0-9-]{36}");
    }

    private boolean validUsername(String username) {
        return username.matches("[\\p{L}\\p{N}_-]{2,24}");
    }

    private boolean validPasswordLength(String password) {
        if (password == null || password.length() > MAX_PASSWORD_LENGTH * 2) {
            return false;
        }
        int length = password.codePointCount(0, password.length());
        return length >= MIN_PASSWORD_LENGTH && length <= MAX_PASSWORD_LENGTH;
    }

    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Incorrect username or password.");
    }
}
