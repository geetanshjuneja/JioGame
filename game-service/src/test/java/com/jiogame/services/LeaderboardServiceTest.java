package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import com.jiogame.db.Player;
import com.jiogame.infra.redis.LeaderboardRedis;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class LeaderboardServiceTest {
    private static final Instant FIRST = Instant.parse("2026-01-01T00:00:00Z");
    private static final String RANKS = "jiogame:{leaderboard}:ranks";
    private static final String READY = "jiogame:{leaderboard}:kafka-ready";

    @Mock MongoTemplate mongo;
    @Mock StringRedisTemplate redis;
    @Mock ZSetOperations<String, String> sortedSet;
    @Mock LeaderboardEventPublisher events;

    private LeaderboardService leaderboard;

    @BeforeEach
    void setUp() {
        leaderboard = new LeaderboardService(mongo, redis, events);
    }

    @Test
    void readsOnlyTheFirstHundredRedisPositionsAndKeepsTheirOrder() {
        var a = entry("a", 2, 50, FIRST);
        var b = entry("b", 1, 20, FIRST);
        when(redis.hasKey(READY)).thenReturn(true);
        when(redis.opsForZSet()).thenReturn(sortedSet);
        when(sortedSet.range(RANKS, 0, 99)).thenReturn(new LinkedHashSet<>(
                List.of(LeaderboardRedis.member(a), LeaderboardRedis.member(b))));
        when(mongo.find(any(Query.class), eq(Player.class))).thenReturn(List.of(
                new Player("b", "Second", FIRST, null, null), new Player("a", "First", FIRST, null, null)));

        assertThat(leaderboard.top100()).containsExactly(
                new LeaderboardService.LeaderboardRow(1, "First", 50, 2, FIRST),
                new LeaderboardService.LeaderboardRow(2, "Second", 20, 1, FIRST));
    }

    @Test
    void distinguishesAnUninitializedRankingFromAnEmptyRanking() {
        when(redis.hasKey(READY)).thenReturn(false, true);
        when(redis.opsForZSet()).thenReturn(sortedSet);

        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(leaderboard::top100)
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(leaderboard.top100()).isEmpty();
        verifyNoInteractions(mongo);
    }

    @Test
    void requestsARebuildThroughKafkaWhenRedisHasNoProjection() {
        when(redis.hasKey(READY)).thenReturn(false, true);

        leaderboard.recoverProjection();
        leaderboard.recoverProjection();

        verify(events).requestRebuild();
    }

    private Ranking entry(String id, int games, long total, Instant date) {
        return new Ranking(id, total, games, date, 1);
    }
}
