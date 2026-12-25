package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class MongoDocumentCompatibilityTest {
    private static final String OLD_PACKAGE = "com.jiogame.quiz.";
    private static final Instant CREATED = Instant.parse("2026-01-01T12:00:00Z");

    private final MappingMongoConverter converter = converter();

    @Test
    void readsExistingAccountsAndSessionsWithTheirOriginalClassNames() {
        var account = legacy("Player", "player").append("username", "GamePlayer")
                .append("usernameKey", "gameplayer").append("createdAt", Date.from(CREATED));
        var session = legacy("AuthService$PlayerSession", "session").append("playerId", "player")
                .append("expiresAt", Date.from(CREATED.plusSeconds(600)));

        assertThat(converter.read(Player.class, account).username()).isEqualTo("GamePlayer");
        assertThat(converter.read(PlayerSession.class, session))
                .isEqualTo(new PlayerSession("session", "player", CREATED.plusSeconds(600)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.jiogame.quiz.Quiz", "com.jiogame.db.Quiz"})
    void readsExistingQuestionsAndAnswersWithTheirOriginalClassNames(String oldGameType) {
        var question = new Document("_class", oldGameType + "$Question").append("_id", "mars")
                .append("prompt", "Which planet is red?").append("options", List.of("Venus", "Mars"))
                .append("correctOption", 1);
        var game = new Document("_id", "quick-trivia").append("_class", oldGameType).append("title", "Quick Trivia")
                .append("questions", List.of(question));

        var answer = new Document("_class", OLD_PACKAGE + "Attempt$Answer").append("questionId", "mars")
                .append("selectedOption", 1).append("points", 10);
        var attempt = legacy("Attempt", "attempt").append("playerId", "player").append("gameId", "quick-trivia")
                .append("activeKey", "player:quick-trivia").append("nextIndex", 1)
                .append("totalScore", 10).append("answers", List.of(answer));

        assertThat(converter.read(Game.class, game).questions())
                .containsExactly(new Game.Question("mars", "Which planet is red?", List.of("Venus", "Mars"), 1));
        assertThat(converter.read(Attempt.class, attempt).answers())
                .containsExactly(new Attempt.Answer("mars", 1, 10));
    }

    private static Document legacy(String type, String id) {
        return new Document("_id", id).append("_class", OLD_PACKAGE + type);
    }

    private static MappingMongoConverter converter() {
        var conversions = MongoCustomConversions.create(adapter -> {});
        var mappingContext = new MongoMappingContext();
        mappingContext.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, mappingContext);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
        return converter;
    }
}
