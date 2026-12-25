package com.jiogame.db;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stores a player's durable ranking and best score per game. */
@Document("leaderboard_entries")
public record LeaderboardEntry(
        @Id String playerId, Map<String, Integer> bestScores, long totalScore,
        Instant lastCompletedAt, long version
) {
    public static LeaderboardEntry empty(String playerId) {
        return new LeaderboardEntry(playerId, Map.of(), 0, Instant.EPOCH, 0);
    }

    public LeaderboardEntry include(String gameId, int score, Instant completedAt) {
        var updated = new HashMap<>(bestScores);
        int previous = updated.getOrDefault(gameId, 0);
        int best = Math.max(previous, score);
        updated.put(gameId, best);
        Instant latest = completedAt.isAfter(lastCompletedAt) ? completedAt : lastCompletedAt;
        return new LeaderboardEntry(playerId, Map.copyOf(updated), totalScore + best - previous,
                latest, version + 1);
    }

    public int gamesCompleted() {
        return bestScores.size();
    }
}
