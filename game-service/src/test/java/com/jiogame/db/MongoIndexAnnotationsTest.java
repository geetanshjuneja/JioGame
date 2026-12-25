package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.StreamSupport;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class MongoIndexAnnotationsTest {
    @Test
    void resolvesIndexNamesKeysAndOptionsFromDocumentAnnotations() {
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> {}).getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(Player.class, PlayerSession.class, Attempt.class, LeaderboardPublishEvent.class));
        context.afterPropertiesSet();
        var resolver = new MongoPersistentEntityIndexResolver(context);

        var username = index(resolver, Player.class);
        assertThat(username.getIndexKeys()).isEqualTo(new Document("usernameKey", 1));
        assertThat(username.getIndexOptions()).containsEntry("name", "unique_account_username")
                .containsEntry("unique", true)
                .containsEntry("partialFilterExpression", new Document("usernameKey", new Document("$type", "string")));

        var session = index(resolver, PlayerSession.class);
        assertThat(session.getIndexKeys()).isEqualTo(new Document("expiresAt", 1));
        assertThat(session.getIndexOptions()).containsEntry("name", "expire_player_sessions")
                .containsEntry("expireAfterSeconds", 0L);

        var active = index(resolver, Attempt.class, "one_active_attempt_per_player_and_game");
        assertThat(active.getIndexKeys()).isEqualTo(new Document("activeKey", 1));
        assertThat(active.getIndexOptions()).containsEntry("unique", true)
                .containsEntry("partialFilterExpression", new Document("activeKey", new Document("$exists", true)));

        var completed = index(resolver, Attempt.class, "player_completed_attempts");
        assertThat(completed.getIndexKeys().entrySet()).containsExactlyElementsOf(new Document("playerId", 1)
                .append("completedAt", 1).entrySet());
        assertThat(completed.getIndexOptions()).containsEntry("name", "player_completed_attempts");

        var outbox = index(resolver, LeaderboardPublishEvent.class);
        assertThat(outbox.getIndexKeys().entrySet()).containsExactlyElementsOf(new Document("queuedAt", 1)
                .append("_id", 1).entrySet());
        assertThat(outbox.getIndexOptions()).containsEntry("name", "leaderboard_outbox_order");
    }

    private IndexDefinition index(MongoPersistentEntityIndexResolver resolver, Class<?> type, String name) {
        return StreamSupport.stream(resolver.resolveIndexFor(type).spliterator(), false)
                .filter(index -> name.equals(index.getIndexOptions().getString("name")))
                .findFirst().orElseThrow();
    }

    private IndexDefinition index(MongoPersistentEntityIndexResolver resolver, Class<?> type) {
        var indexes = StreamSupport.stream(resolver.resolveIndexFor(type).spliterator(), false).toList();
        assertThat(indexes).hasSize(1);
        return indexes.getFirst();
    }
}
