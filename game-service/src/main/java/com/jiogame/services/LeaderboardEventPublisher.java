package com.jiogame.services;

import com.jiogame.db.LeaderboardPublishEvent;
import com.jiogame.db.MongoFields;
import com.jiogame.infra.kafka.LeaderboardKafka;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** Sends committed leaderboard events immediately and retries events still in the outbox. */
@Service
class LeaderboardEventPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(LeaderboardEventPublisher.class);
    private static final int RETRY_LIMIT = 100;

    private final MongoTemplate mongo;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;
    private final TaskExecutor executor;
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    LeaderboardEventPublisher(MongoTemplate mongo, KafkaTemplate<String, String> kafka, ObjectMapper json,
                              @Value(LeaderboardKafka.TOPIC) String topic,
                              @Qualifier("leaderboardPublisherExecutor") TaskExecutor executor) {
        this.mongo = mongo;
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
        this.executor = executor;
    }

    void requestRebuild() {
        var rebuild = Query.query(Criteria.where(MongoFields.ID).is(LeaderboardPublishEvent.REBUILD_ID));
        var event = mongo.findAndModify(rebuild, new Update().setOnInsert(LeaderboardPublishEvent.QUEUED_AT, Instant.now()),
                FindAndModifyOptions.options().upsert(true).returnNew(true), LeaderboardPublishEvent.class);
        publish(event);
    }

    /** Queues the Kafka send so broker delays stay off the game-completion request thread. */
    void publish(LeaderboardPublishEvent event) {
        if (!inFlight.add(event.id())) {
            return;
        }
        try {
            executor.execute(() -> send(event));
        } catch (TaskRejectedException overloaded) {
            finish(event, overloaded);
        }
    }

    @Scheduled(fixedDelayString = "${jiogame.leaderboard.retry-delay:5000}")
    public void retryPending() {
        var pending = new Query().with(Sort.by(LeaderboardPublishEvent.QUEUED_AT, MongoFields.ID)).limit(RETRY_LIMIT);
        mongo.find(pending, LeaderboardPublishEvent.class).forEach(this::publish);
    }

    private void send(LeaderboardPublishEvent event) {
        try {
            String key = event.ranking() == null ? event.id() : event.ranking().playerId();
            kafka.send(topic, key, json.writeValueAsString(event))
                    .thenRunAsync(() -> acknowledge(event), executor)
                    .whenComplete((ignored, failure) -> finish(event, failure));
        } catch (RuntimeException failure) {
            finish(event, failure);
        }
    }

    private void acknowledge(LeaderboardPublishEvent event) {
        // Match the generation as well as the ID because rebuild requests reuse an ID.
        var published = Query.query(Criteria.where(MongoFields.ID).is(event.id()).and(LeaderboardPublishEvent.QUEUED_AT).is(event.queuedAt()));
        mongo.remove(published, LeaderboardPublishEvent.class);
    }

    private void finish(LeaderboardPublishEvent event, Throwable failure) {
        inFlight.remove(event.id());
        if (failure != null) {
            LOG.warn("Leaderboard event {} remains pending: {}", event.id(), failure.getMessage());
        }
    }
}
