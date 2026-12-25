package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import com.jiogame.db.Player;
import com.jiogame.infra.redis.LeaderboardRedis;
import com.jiogame.services.interfaces.LeaderboardService;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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

    private LeaderboardServiceImpl leaderboard;

    @BeforeEach
    void setUp() {
        leaderboard = new LeaderboardServiceImpl(mongo, redis, events);
    }

    @Test
    void readsOnlyTheFirstHundredRedisPositionsAndKeepsTheirOrder() {
        var a = entry("a", 2, 50, FIRST);
        var b = entry("b", 1, 20, FIRST);
        when(redis.hasKey(READY)).thenReturn(true);
        when(redis.opsForZSet()).thenReturn(sortedSet);
        when(sortedSet.zCard(RANKS)).thenReturn(108L);
        when(sortedSet.range(RANKS, 0, 99)).thenReturn(new LinkedHashSet<>(
                List.of(LeaderboardRedis.member(a), LeaderboardRedis.member(b))));
        when(mongo.find(any(Query.class), eq(Player.class))).thenReturn(List.of(
                new Player("b", "Second", FIRST, null, null), new Player("a", "First", FIRST, null, null)));

        assertThat(leaderboard.top100()).containsExactly(
                new LeaderboardService.LeaderboardRow(1, "First", 50, 2, FIRST),
                new LeaderboardService.LeaderboardRow(2, "Second", 20, 1, FIRST));
    }

    @Test
    void readsOnlyTheRequestedPageWithAbsoluteRanks() {
        var first = entry("a", 2, 50, FIRST);
        var second = entry("b", 1, 20, FIRST);
        when(redis.hasKey(READY)).thenReturn(true);
        when(redis.opsForZSet()).thenReturn(sortedSet);
        when(sortedSet.zCard(RANKS)).thenReturn(5L);
        when(sortedSet.range(RANKS, 2, 3)).thenReturn(new LinkedHashSet<>(List.of(
                LeaderboardRedis.member(first), LeaderboardRedis.member(second))));
        when(mongo.find(any(Query.class), eq(Player.class))).thenReturn(List.of(
                new Player("b", "Fourth", FIRST, null, null), new Player("a", "Third", FIRST, null, null)));

        var page = leaderboard.page(1, 2);

        assertThat(page.hasNext()).isTrue();
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.items()).containsExactly(
                new LeaderboardService.LeaderboardRow(3, "Third", 50, 2, FIRST),
                new LeaderboardService.LeaderboardRow(4, "Fourth", 20, 1, FIRST));
        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(query.capture(), eq(Player.class));
        assertThat(query.getValue().getQueryObject().get("_id", Document.class).getList("$in", String.class))
                .containsExactly("a", "b");
    }

    @Test
    void readsTheEleventhPageWithRanksAboveOneHundred() {
        var player = entry("a", 1, 10, FIRST);
        when(redis.hasKey(READY)).thenReturn(true);
        when(redis.opsForZSet()).thenReturn(sortedSet);
        when(sortedSet.zCard(RANKS)).thenReturn(105L);
        when(sortedSet.range(RANKS, 100, 104)).thenReturn(Set.of(LeaderboardRedis.member(player)));
        when(mongo.find(any(Query.class), eq(Player.class)))
                .thenReturn(List.of(new Player("a", "Last page", FIRST, null, null)));

        assertThat(leaderboard.page(10, 10)).isEqualTo(new LeaderboardService.LeaderboardPage(
                List.of(new LeaderboardService.LeaderboardRow(101, "Last page", 10, 1, FIRST)), 10, 10, false, 11));
    }

    @Test
    void validatesPageParametersBeforeAccessingRedis() {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(() -> leaderboard.page(-1, 10))
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(() -> leaderboard.page(0, 101))
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(redis, mongo);
    }

    @Test
    void returnsTheAvailablePageCountPastTheLastPageWithoutLoadingPlayers() {
        when(redis.hasKey(READY)).thenReturn(true);
        when(redis.opsForZSet()).thenReturn(sortedSet);
        when(sortedSet.zCard(RANKS)).thenReturn(128L);

        assertThat(leaderboard.page(Long.MAX_VALUE, 10)).isEqualTo(
                new LeaderboardService.LeaderboardPage(List.of(), Long.MAX_VALUE, 10, false, 13));
        verify(sortedSet, never()).range(eq(RANKS), anyLong(), anyLong());
        verifyNoInteractions(mongo);
    }

    @Test
    void distinguishesAnUninitializedRankingFromAnEmptyRanking() {
        when(redis.hasKey(READY)).thenReturn(false, true);
        when(redis.opsForZSet()).thenReturn(sortedSet);

        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(leaderboard::top100)
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(leaderboard.page(0, 10)).isEqualTo(
                new LeaderboardService.LeaderboardPage(List.of(), 0, 10, false, 0));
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
