package com.jiogame.db;

import java.time.Instant;
import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Stores one playthrough. The active key is reserved for start-or-resume requests.
 * Explicitly started attempts can coexist with other unfinished attempts.
 */
@Document("attempts")
@CompoundIndex(name = "player_completed_attempts", def = "{ 'playerId': 1, 'completedAt': 1 }")
public record Attempt(
        @Id String id, String playerId, String gameId,
        @Indexed(name = "one_active_attempt_per_player_and_game", unique = true,
                partialFilter = "{ 'activeKey': { '$exists': true } }")
        String activeKey,
        List<Answer> answers, int nextIndex, int totalScore, Instant completedAt, Instant startedAt, Game gameSnapshot
) {
    public Attempt(String id, String playerId, String gameId, String activeKey,
                   List<Answer> answers, int nextIndex, int totalScore, Instant completedAt, Instant startedAt) {
        this(id, playerId, gameId, activeKey, answers, nextIndex, totalScore, completedAt, startedAt, null);
    }

    public record Answer(String questionId, Integer selectedOption, int points,
                         List<Integer> selectedOptions, String value) {
        public Answer(String questionId, int selectedOption, int points) {
            this(questionId, selectedOption, points, null, null);
        }
    }
}
