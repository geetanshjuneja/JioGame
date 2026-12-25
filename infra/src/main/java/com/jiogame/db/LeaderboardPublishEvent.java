package com.jiogame.db;

import java.time.Instant;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stores a Kafka event until the broker acknowledges it. A rebuild request has no player update. */
@Document("leaderboard_outbox")
@CompoundIndex(name = "leaderboard_outbox_order",
        def = "{ '" + LeaderboardPublishEvent.QUEUED_AT + "': 1, '" + MongoFields.ID + "': 1 }")
public record LeaderboardPublishEvent(@Id String id, Instant queuedAt, Ranking ranking) {
    public static final String QUEUED_AT = "queuedAt";

    public static final String REBUILD_ID = "rebuild";

    public static LeaderboardPublishEvent forCompletion(String attemptId, LeaderboardEntry entry) {
        return new LeaderboardPublishEvent(attemptId, Instant.now(), Ranking.from(entry));
    }

    /** Carries the full player ranking so a later version supersedes any earlier event. */
    public record Ranking(String playerId, long totalScore, int gamesCompleted, Instant lastCompletedAt, long version) {
        public static Ranking from(LeaderboardEntry entry) {
            return new Ranking(entry.playerId(), entry.totalScore(), entry.gamesCompleted(),
                    entry.lastCompletedAt(), entry.version());
        }
    }
}
