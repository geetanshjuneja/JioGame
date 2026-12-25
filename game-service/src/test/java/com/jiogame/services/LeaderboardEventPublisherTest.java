package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.LeaderboardPublishEvent;
import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LeaderboardEventPublisherTest {
    private static final String TOPIC = "leaderboard-test";
    private static final Instant TIME = Instant.parse("2026-01-01T00:00:00Z");
    private static final LeaderboardPublishEvent EVENT =
            new LeaderboardPublishEvent("attempt", TIME, new Ranking("player", 30, 2, TIME, 1));

    @Mock MongoTemplate mongo;
    @Mock KafkaTemplate<String, String> kafka;
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void queuesTheSendImmediatelyAndDeletesTheEventOnlyAfterBrokerAcknowledgment() {
        var tasks = new ArrayDeque<Runnable>();
        var acknowledged = new CompletableFuture<SendResult<String, String>>();
        when(kafka.send(eq(TOPIC), eq("player"), anyString())).thenAnswer(call -> {
            assertThat(json.readValue(call.getArgument(2, String.class), LeaderboardPublishEvent.class)).isEqualTo(EVENT);
            return acknowledged;
        });
        var publisher = publisher(tasks::addLast);

        publisher.publish(EVENT);
        verifyNoInteractions(kafka, mongo);

        tasks.removeFirst().run();
        verifyNoInteractions(mongo);

        acknowledged.complete(null);
        verifyNoInteractions(mongo);

        tasks.removeFirst().run();
        var removed = ArgumentCaptor.forClass(Query.class);
        verify(mongo).remove(removed.capture(), eq(LeaderboardPublishEvent.class));
        assertThat(removed.getValue().getQueryObject())
                .isEqualTo(new Document("_id", "attempt").append("queuedAt", TIME));
    }

    @Test
    void retriesAFailedSendWithoutSendingAnInFlightEventAgain() {
        var acknowledged = new CompletableFuture<SendResult<String, String>>();
        when(mongo.find(any(Query.class), eq(LeaderboardPublishEvent.class))).thenReturn(List.of(EVENT));
        when(kafka.send(eq(TOPIC), eq("player"), anyString())).thenReturn(acknowledged)
                .thenReturn(CompletableFuture.completedFuture(null));
        var publisher = publisher(Runnable::run);

        publisher.publish(EVENT);
        publisher.retryPending();
        verify(kafka).send(eq(TOPIC), eq("player"), anyString());

        acknowledged.completeExceptionally(new IllegalStateException("broker unavailable"));
        verify(mongo, never()).remove(any(Query.class), eq(LeaderboardPublishEvent.class));

        publisher.retryPending();
        verify(mongo).remove(any(Query.class), eq(LeaderboardPublishEvent.class));
    }

    @Test
    void leavesTheEventInMongoWhenTheExecutorRejectsTheSend() {
        TaskExecutor executor = task -> { throw new TaskRejectedException("queue full"); };

        publisher(executor).publish(EVENT);

        verifyNoInteractions(mongo, kafka);
    }

    private LeaderboardEventPublisher publisher(TaskExecutor executor) {
        return new LeaderboardEventPublisher(mongo, kafka, json, TOPIC, executor);
    }
}
