package com.jiogame.services;

import com.jiogame.db.Attempt;
import com.jiogame.db.LeaderboardEntry;
import com.jiogame.db.LeaderboardPublishEvent;
import com.jiogame.services.interfaces.GameCompletionService;
import com.mongodb.MongoException;
import com.mongodb.ReadConcern;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import com.mongodb.client.MongoClient;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/** Commits the final answer and its pending leaderboard update together. */
@Service
class GameCompletionServiceImpl implements GameCompletionService {
    private static final TransactionOptions TRANSACTION = TransactionOptions.builder()
            .readConcern(ReadConcern.SNAPSHOT).writeConcern(WriteConcern.MAJORITY).build();

    private final MongoClient client;
    private final MongoTemplate mongo;
    private final LeaderboardEventPublisher publisher;

    GameCompletionServiceImpl(MongoClient client, MongoTemplate mongo, LeaderboardEventPublisher publisher) {
        this.client = client;
        this.mongo = mongo;
        this.publisher = publisher;
    }

    @Override
    public Attempt complete(Query expectedStep, Update changes) {
        Completion completion;
        try {
            completion = commit(expectedStep, changes);
        } catch (DuplicateKeyException concurrentInitialization) {
            // Another completion or the historical backfill inserted the first entry for this player.
            completion = commit(expectedStep, changes);
        }
        if (completion == null) {
            return null;
        }

        publisher.publish(completion.event());
        return completion.attempt();
    }

    private Completion commit(Query expectedStep, Update changes) {
        try (var session = client.startSession()) {
            return session.withTransaction(() -> {
                try {
                    return saveCompletion(mongo.withSession(session), expectedStep, changes);
                } catch (DataAccessException failure) {
                    if (failure.getMostSpecificCause() instanceof MongoException mongoFailure
                            && mongoFailure.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                        throw mongoFailure;
                    }
                    throw failure;
                }
            }, TRANSACTION);
        }
    }

    private Completion saveCompletion(MongoOperations operations, Query expectedStep, Update changes) {
        Attempt attempt = operations.findAndModify(expectedStep, changes,
                FindAndModifyOptions.options().returnNew(true), Attempt.class);
        if (attempt == null) {
            return null;
        }

        LeaderboardEntry existing = operations.findById(attempt.playerId(), LeaderboardEntry.class);
        LeaderboardEntry entry = existing == null
                ? initialEntry(operations, attempt.playerId())
                : existing.include(attempt.gameId(), attempt.totalScore(), attempt.completedAt());
        operations.save(entry);
        var event = LeaderboardPublishEvent.forCompletion(attempt.id(), entry);
        operations.insert(event);
        return new Completion(attempt, event);
    }

    private LeaderboardEntry initialEntry(MongoOperations operations, String playerId) {
        LeaderboardEntry entry = LeaderboardEntry.empty(playerId);
        var complete = Query.query(Criteria.where(Attempt.PLAYER_ID).is(playerId).and(Attempt.COMPLETED_AT).ne(null));
        for (Attempt attempt : operations.find(complete, Attempt.class)) {
            entry = entry.include(attempt.gameId(), attempt.totalScore(), attempt.completedAt());
        }
        return entry;
    }

    private record Completion(Attempt attempt, LeaderboardPublishEvent event) {}
}
