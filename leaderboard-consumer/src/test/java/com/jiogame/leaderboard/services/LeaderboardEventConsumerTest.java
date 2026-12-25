package com.jiogame.leaderboard.services;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.LeaderboardEntry;
import com.jiogame.db.LeaderboardPublishEvent;
import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.RedisConnectionFailureException;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LeaderboardEventConsumerTest {
    private static final Instant TIME = Instant.parse("2026-01-01T00:00:00Z");
    private static final Ranking FIRST = new Ranking("first", 30, 2, TIME, 1);
    private static final Ranking SECOND = new Ranking("second", 50, 1, TIME, 2);

    @Mock MongoTemplate mongo;
    @Mock RedisLeaderboardProjection projection;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void appliesAllRankingsFromOnePollInOneRedisBatch() {
        new LeaderboardEventConsumer(mongo, projection, json).consume(List.of(message(FIRST), message(SECOND)));

        verify(projection).publish(List.of(FIRST, SECOND));
        verifyNoInteractions(mongo);
    }

    @Test
    void propagatesRedisFailuresSoKafkaCanRetryWithoutCommittingOffsets() {
        doThrow(new RedisConnectionFailureException("offline")).when(projection).publish(anyList());

        assertThatThrownBy(() -> new LeaderboardEventConsumer(mongo, projection, json)
                .consume(List.of(message(FIRST)))).isInstanceOf(RedisConnectionFailureException.class);

        verify(projection, never()).markReady();
    }

    @Test
    void rebuildsStoredRankingsAndAppliesLiveUpdatesBeforeMarkingRedisReady() {
        var entry = new LeaderboardEntry("second", Map.of("trivia", 50), 50, TIME, 2);
        when(mongo.stream(any(Query.class), eq(LeaderboardEntry.class))).thenReturn(Stream.of(entry));
        String rebuild = json.writeValueAsString(new LeaderboardPublishEvent(LeaderboardPublishEvent.REBUILD_ID, TIME, null));

        new LeaderboardEventConsumer(mongo, projection, json).consume(List.of(rebuild, message(FIRST)));

        var order = inOrder(projection);
        order.verify(projection).publish(List.of(SECOND));
        order.verify(projection).publish(List.of(FIRST));
        order.verify(projection).markReady();
    }

    private String message(Ranking ranking) {
        return json.writeValueAsString(new LeaderboardPublishEvent("attempt", TIME, ranking));
    }
}
