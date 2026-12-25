package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.Player;
import com.jiogame.db.PlayerSession;
import com.jiogame.services.interfaces.AuthService;
import java.time.Instant;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final String TOKEN = "aabbccdd-0000-4000-8000-000000000001";
    private static final String PASSWORD = "a-test-password";
    private static final Pbkdf2PasswordEncoder ENCODER = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private static final Player PLAYER = new Player("owner", "GamePlayer", Instant.EPOCH, "gameplayer",
            ENCODER.encode(PASSWORD));

    @Mock MongoTemplate mongo;

    @Test
    void registrationNormalizesTheNameHashesThePasswordAndIssuesASeparateSession() {
        when(mongo.insert(any(Player.class))).thenAnswer(call -> call.getArgument(0));
        Instant before = Instant.now();

        var signedIn = new AuthServiceImpl(mongo).register("  GamePlayer ", PASSWORD, null, false);

        var player = ArgumentCaptor.forClass(Player.class);
        var session = ArgumentCaptor.forClass(PlayerSession.class);
        verify(mongo).insert(player.capture());
        verify(mongo).insert(session.capture());
        assertThat(signedIn.admin()).isFalse();
        assertThat(player.getValue().usernameKey()).isEqualTo("gameplayer");
        assertThat(player.getValue().passwordHash()).isNotEqualTo(PASSWORD);
        assertThat(ENCODER.matches(PASSWORD, player.getValue().passwordHash())).isTrue();
        assertThat(signedIn.username()).isEqualTo("GamePlayer");
        assertThat(signedIn.token()).isEqualTo(session.getValue().id()).isNotEqualTo(player.getValue().id());
        assertThat(session.getValue().playerId()).isEqualTo(player.getValue().id());
        assertThat(session.getValue().expiresAt()).isBetween(
                before.plus(AuthService.SESSION_DURATION), Instant.now().plus(AuthService.SESSION_DURATION));
    }

    @Test
    void provisionsAnAdministratorWithAHashedPassword() {
        new AuthServiceImpl(mongo).provisionAdmin("  SiteAdmin ", PASSWORD);

        var account = ArgumentCaptor.forClass(Player.class);
        verify(mongo).insert(account.capture());
        assertThat(account.getValue().isAdmin()).isTrue();
        assertThat(account.getValue().usernameKey()).isEqualTo("siteadmin");
        assertThat(ENCODER.matches(PASSWORD, account.getValue().passwordHash())).isTrue();
    }

    @Test
    void refusesToElevateAnExistingPlayerThroughBootstrap() {
        when(mongo.findOne(any(Query.class), eq(Player.class))).thenReturn(PLAYER);

        assertThatIllegalStateException()
                .isThrownBy(() -> new AuthServiceImpl(mongo).provisionAdmin(PLAYER.username(), PASSWORD))
                .withMessageContaining("existing player");
    }

    @Test
    void rejectsInvalidUsernamesAndPasswordsBeforeWriting() {
        var service = new AuthServiceImpl(mongo);

        assertStatus(HttpStatus.BAD_REQUEST, () -> service.register("?", PASSWORD, null, false));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.register("GamePlayer", "short", null, false));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.register("GamePlayer", "x".repeat(129), null, false));
        verifyNoInteractions(mongo);
    }

    @Test
    void rejectsRegistrationIfTheRequestAlreadyHasASignedInPlayer() {
        var service = new AuthServiceImpl(mongo);
        assertStatus(HttpStatus.CONFLICT, () -> service.register("GamePlayer", PASSWORD, TOKEN, true));
        verifyNoInteractions(mongo);
    }

    @Test
    void mapsDuplicateAccountNamesToConflict() {
        when(mongo.insert(any(Player.class))).thenThrow(new DuplicateKeyException("existing username"));

        assertStatus(HttpStatus.CONFLICT, () -> new AuthServiceImpl(mongo).register("GamePlayer", PASSWORD, null, false));
    }

    @Test
    void upgradesTheLegacyPlayerInPlaceAndKeepsTheSamePlayerId() {
        var guest = new Player(TOKEN, "Guest", Instant.now(), null, null);
        when(mongo.findOne(any(Query.class), eq(Player.class))).thenReturn(guest);
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Player.class))).thenReturn(
                        new Player(guest.id(), "GamePlayer", guest.createdAt(), "gameplayer", PLAYER.passwordHash()));

        var signedIn = new AuthServiceImpl(mongo).register("GamePlayer", PASSWORD, TOKEN, false);

        var updateQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findAndModify(updateQuery.capture(), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Player.class));
        assertThat(updateQuery.getValue().getQueryObject()).containsEntry("_id", guest.id())
                .containsEntry("passwordHash", new Document("$exists", false));
        var session = ArgumentCaptor.forClass(PlayerSession.class);
        verify(mongo).insert(session.capture());
        assertThat(session.getValue().playerId()).isEqualTo(TOKEN);
        assertThat(signedIn.token()).isNotEqualTo(TOKEN);
    }

    @Test
    void loginLooksUpTheNormalizedNameAndRevokesThePriorToken() {
        when(mongo.findOne(any(Query.class), eq(Player.class))).thenReturn(PLAYER);

        var result = new AuthServiceImpl(mongo).login("GAMEPLAYER", PASSWORD, TOKEN);

        var lookup = ArgumentCaptor.forClass(Query.class);
        var removal = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(lookup.capture(), eq(Player.class));
        verify(mongo).remove(removal.capture(), eq(PlayerSession.class));
        assertThat(lookup.getValue().getQueryObject()).containsEntry("usernameKey", "gameplayer");
        assertThat(removal.getValue().getQueryObject()).containsEntry("_id", TOKEN);
        assertThat(result.username()).isEqualTo(PLAYER.username());
        assertThat(result.token()).isNotEqualTo(TOKEN);
    }

    @Test
    void wrongPasswordAndUnknownUserReturnTheSameLoginError() {
        when(mongo.findOne(any(Query.class), eq(Player.class))).thenReturn(PLAYER, (Player) null);
        var service = new AuthServiceImpl(mongo);

        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> service.login("GamePlayer", "wrong-password", null))
                .satisfies(AuthServiceTest::assertInvalidCredentials);
        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> service.login("SomeoneElse", PASSWORD, null))
                .satisfies(AuthServiceTest::assertInvalidCredentials);
    }

    @Test
    void rejectsExpiredSessionsEvenBeforeMongoRemovesThem() {
        when(mongo.findById(TOKEN, PlayerSession.class))
                .thenReturn(new PlayerSession(TOKEN, PLAYER.id(), Instant.EPOCH));

        assertThat(new AuthServiceImpl(mongo).findSignedInPlayer(TOKEN)).isNull();
    }

    @Test
    void resolvesThePlayerIdFromAnUnexpiredSession() {
        when(mongo.findById(TOKEN, PlayerSession.class))
                .thenReturn(new PlayerSession(TOKEN, PLAYER.id(), Instant.now().plusSeconds(60)));
        when(mongo.findById(PLAYER.id(), Player.class)).thenReturn(PLAYER);

        assertThat(new AuthServiceImpl(mongo).findSignedInPlayer(TOKEN)).isEqualTo(PLAYER);
    }

    private static void assertInvalidCredentials(ResponseStatusException error) {
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(error.getReason()).isEqualTo("Incorrect username or password.");
    }

    private static void assertStatus(HttpStatus status, Runnable operation) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(operation::run)
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(status));
    }
}
