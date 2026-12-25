package com.jiogame.leaderboard.services;

import com.jiogame.db.LeaderboardEntry;
import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import com.jiogame.db.LeaderboardPublishEvent;
import com.jiogame.infra.kafka.LeaderboardKafka;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** Applies each Kafka poll to Redis before the listener acknowledges its offsets. */
@Service
class LeaderboardEventConsumer {
    private static final int REBUILD_BATCH_SIZE = 100;

    private final MongoTemplate mongo;
    private final RedisLeaderboardProjection projection;
    private final ObjectMapper json;

    LeaderboardEventConsumer(MongoTemplate mongo, RedisLeaderboardProjection projection, ObjectMapper json) {
        this.mongo = mongo;
        this.projection = projection;
        this.json = json;
    }

    @KafkaListener(topics = LeaderboardKafka.TOPIC, groupId = "${jiogame.leaderboard.consumer-group}")
    public void consume(List<String> messages) {
        var updates = new ArrayList<Ranking>(messages.size());
        boolean rebuild = false;
        for (String message : messages) {
            var event = json.readValue(message, LeaderboardPublishEvent.class);
            if (LeaderboardPublishEvent.REBUILD_ID.equals(event.id())) {
                rebuild = true;
            } else {
                updates.add(event.ranking());
            }
        }
        if (rebuild) {
            rebuild();
        }
        projection.publish(updates);
        if (rebuild) {
            projection.markReady();
        }
    }

    private void rebuild() {
        try (var entries = mongo.stream(new Query(), LeaderboardEntry.class)) {
            var batch = new ArrayList<Ranking>(REBUILD_BATCH_SIZE);
            var iterator = entries.iterator();
            while (iterator.hasNext()) {
                batch.add(Ranking.from(iterator.next()));
                if (batch.size() == REBUILD_BATCH_SIZE) {
                    projection.publish(batch);
                    batch.clear();
                }
            }
            projection.publish(batch);
        }
    }
}
