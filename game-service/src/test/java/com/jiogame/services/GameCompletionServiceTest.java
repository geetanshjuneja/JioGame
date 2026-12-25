package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.Attempt;
import com.jiogame.db.LeaderboardEntry;
import com.jiogame.db.LeaderboardPublishEvent;
import com.mongodb.TransactionOptions;
import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;
import com.mongodb.client.TransactionBody;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

@ExtendWith(MockitoExtension.class)
class GameCompletionServiceTest {
    private static final Instant DATE = Instant.parse("2026-01-01T00:00:00Z");
    private static final Attempt FINISHED = new Attempt("attempt", "player", "new", null,
            List.of(), 5, 40, DATE, DATE);

    @Mock MongoClient client;
    @Mock ClientSession session;
    @Mock MongoTemplate mongo;
    @Mock MongoTemplate transaction;
    @Mock LeaderboardEventPublisher publisher;

    private final Query expected = new Query();
    private final Update changes = new Update().set("completedAt", DATE);

    @BeforeEach
    void setUp() {
        when(client.startSession()).thenReturn(session);
        when(mongo.withSession(session)).thenReturn(transaction);
        when(session.withTransaction(any(TransactionBody.class), any(TransactionOptions.class)))
                .thenAnswer(call -> {
                    Object result = call.getArgument(0, TransactionBody.class).execute();
                    verifyNoInteractions(publisher);
                    return result;
                });
    }

    @Test
    void insertsTheRankingEventInTheTransactionAndDispatchesItAfterCommit() {
        when(transaction.findAndModify(eq(expected), eq(changes), any(FindAndModifyOptions.class), eq(Attempt.class)))
                .thenReturn(FINISHED);
        var earlier = new Attempt("older", "player", "older-game", null, List.of(), 5, 20, DATE.minusSeconds(10), DATE);
        when(transaction.find(any(Query.class), eq(Attempt.class))).thenReturn(List.of(earlier, FINISHED));

        assertThat(new GameCompletionServiceImpl(client, mongo, publisher).complete(expected, changes))
                .isEqualTo(FINISHED);

        var ranking = ArgumentCaptor.forClass(LeaderboardEntry.class);
        var event = ArgumentCaptor.forClass(LeaderboardPublishEvent.class);
        var order = inOrder(transaction, session, publisher);
        order.verify(transaction).save(ranking.capture());
        order.verify(transaction).insert(event.capture());
        order.verify(session).close();
        order.verify(publisher).publish(event.getValue());
        assertThat(ranking.getValue().totalScore()).isEqualTo(60);
        assertThat(ranking.getValue().gamesCompleted()).isEqualTo(2);
        assertThat(event.getValue().id()).isEqualTo(FINISHED.id());
        assertThat(event.getValue().ranking()).isEqualTo(LeaderboardPublishEvent.Ranking.from(ranking.getValue()));
    }

    @Test
    void doesNotEnqueueAnEventWhenAnotherSubmissionAlreadyFinishedTheAttempt() {
        assertThat(new GameCompletionServiceImpl(client, mongo, publisher).complete(expected, changes)).isNull();

        verify(transaction, never()).save(any(LeaderboardEntry.class));
        verify(transaction, never()).insert(any(LeaderboardPublishEvent.class));
        verifyNoInteractions(publisher);
    }
}
