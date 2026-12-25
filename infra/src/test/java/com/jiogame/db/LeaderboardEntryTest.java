package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LeaderboardEntryTest {
    private static final Instant FIRST = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void sumsBestScoresAndUpdatesTheLatestFinishEvenWhenAReplayScoresLess() {
        var entry = LeaderboardEntry.empty("player")
                .include("trivia", 30, FIRST)
                .include("logic", 50, FIRST.plusSeconds(60))
                .include("trivia", 40, FIRST.plusSeconds(120))
                .include("trivia", 20, FIRST.plusSeconds(180));

        assertThat(entry.totalScore()).isEqualTo(90);
        assertThat(entry.bestScores()).isEqualTo(Map.of("trivia", 40, "logic", 50));
        assertThat(entry.gamesCompleted()).isEqualTo(2);
        assertThat(entry.lastCompletedAt()).isEqualTo(FIRST.plusSeconds(180));
        assertThat(entry.version()).isEqualTo(4);
    }

    @Test
    void countsZeroScoreCompletionsAndRetainsNewestTimestampForOutOfOrderResults() {
        var entry = LeaderboardEntry.empty("player")
                .include("trivia", 0, FIRST.plusSeconds(60))
                .include("logic", 10, FIRST);

        assertThat(entry.gamesCompleted()).isEqualTo(2);
        assertThat(entry.totalScore()).isEqualTo(10);
        assertThat(entry.lastCompletedAt()).isEqualTo(FIRST.plusSeconds(60));
    }
}
