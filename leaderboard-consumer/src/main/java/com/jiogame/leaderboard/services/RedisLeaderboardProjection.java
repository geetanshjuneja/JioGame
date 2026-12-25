package com.jiogame.leaderboard.services;

import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import com.jiogame.infra.redis.LeaderboardRedis;
import java.util.List;
import java.util.Locale;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/** Applies versioned updates to the Redis sorted set in one command per batch. */
@Service
class RedisLeaderboardProjection {
    private static final DefaultRedisScript<Long> PUBLISH =
            new DefaultRedisScript<>();

    static {
        PUBLISH.setLocation(new ClassPathResource("redis/publish-leaderboard-batch.lua"));
        PUBLISH.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;

    RedisLeaderboardProjection(StringRedisTemplate redis) {
        this.redis = redis;
    }

    void markReady() {
        redis.opsForValue().set(LeaderboardRedis.READY, "1");
    }

    void publish(List<Ranking> rankings) {
        if (rankings.isEmpty()) {
            return;
        }
        var arguments = new String[rankings.size() * 3];
        int index = 0;
        for (Ranking ranking : rankings) {
            arguments[index++] = ranking.playerId();
            arguments[index++] = String.format(Locale.ROOT, "%019d", ranking.version());
            arguments[index++] = LeaderboardRedis.member(ranking);
        }
        redis.execute(PUBLISH, List.of(LeaderboardRedis.RANKS, LeaderboardRedis.PUBLISHED), (Object[]) arguments);
    }
}
