package com.jiogame.infra.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LeaderboardRedisTest {
    private static final Instant FIRST = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void equalScoreRedisMembersSortByPointsCountNewestFinishAndStableId() {
        var a = entry("a", 2, 50, FIRST.plusSeconds(1));
        var b = entry("b", 2, 50, FIRST.plusSeconds(1));
        var older = entry("older", 2, 50, FIRST);
        var fewer = entry("fewer", 1, 50, FIRST.plusSeconds(2));
        var higher = entry("higher", 1, 60, FIRST);
        var ordered = Stream.of(b, fewer, older, higher, a)
                .map(LeaderboardRedis::member).sorted().toList();

        assertThat(ordered).containsExactlyElementsOf(List.of(higher, a, b, older, fewer).stream()
                .map(LeaderboardRedis::member).toList());
    }

    private Ranking entry(String id, int games, long total, Instant date) {
        return new Ranking(id, total, games, date, 1);
    }
}
