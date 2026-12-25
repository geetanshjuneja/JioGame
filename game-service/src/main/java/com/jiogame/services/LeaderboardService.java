package com.jiogame.services;

import com.jiogame.db.Attempt;
import com.jiogame.db.LeaderboardEntry;
import com.jiogame.db.Player;
import com.jiogame.infra.redis.LeaderboardRedis;
import com.jiogame.infra.redis.LeaderboardRedis.RankedPlayer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Backfills historical scores and reads the top 100 from Redis. */
@Service
public class LeaderboardService implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(LeaderboardService.class);
    private static final int TOP_LIMIT = 100;
    private final MongoTemplate mongo;
    private final StringRedisTemplate redis;
    private final LeaderboardEventPublisher events;

    LeaderboardService(MongoTemplate mongo, StringRedisTemplate redis, LeaderboardEventPublisher events) {
        this.mongo = mongo;
        this.redis = redis;
        this.events = events;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        backfillCompletedGames();
        events.requestRebuild();
    }

    @Scheduled(initialDelayString = "${jiogame.leaderboard.recovery-delay:5000}",
               fixedDelayString = "${jiogame.leaderboard.recovery-delay:5000}")
    public void recoverProjection() {
        try {
            if (!Boolean.TRUE.equals(redis.hasKey(LeaderboardRedis.READY))) {
                events.requestRebuild();
            }
        } catch (DataAccessException failure) {
            LOG.debug("Leaderboard recovery will retry on the next cycle", failure);
        }
    }

    public List<LeaderboardRow> top100() {
        return page(0, TOP_LIMIT).items();
    }

    /** Reads the requested rank range and counts pages across the full sorted set. */
    public LeaderboardPage page(long page, int size) {
        if (page < 0 || size < 1 || size > TOP_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use page >= 0 and a size between 1 and 100.");
        }
        long offset;
        List<RankedPlayer> ranks;
        long totalPages;
        try {
            if (!Boolean.TRUE.equals(redis.hasKey(LeaderboardRedis.READY))) {
                throw unavailable();
            }
            var sortedSet = redis.opsForZSet();
            long rankedPlayers = Objects.requireNonNullElse(sortedSet.zCard(LeaderboardRedis.RANKS), 0L);
            totalPages = Math.ceilDiv(rankedPlayers, size);
            if (page >= totalPages) {
                return new LeaderboardPage(List.of(), page, size, false, totalPages);
            }
            offset = page * size;
            long last = offset + Math.min(size, rankedPlayers - offset) - 1;
            var members = sortedSet.range(LeaderboardRedis.RANKS, offset, last);
            ranks = members == null ? List.of() : members.stream().map(RankedPlayer::parse).toList();
        } catch (DataAccessException failure) {
            throw unavailable();
        }

        boolean hasNext = page + 1 < totalPages;
        if (ranks.isEmpty()) {
            return new LeaderboardPage(List.of(), page, size, hasNext, totalPages);
        }

        var playerIds = ranks.stream().map(RankedPlayer::playerId).toList();
        Map<String, Player> players = mongo.find(Query.query(Criteria.where("_id").in(playerIds)), Player.class)
                .stream().collect(Collectors.toMap(Player::id, Function.identity()));
        var result = new ArrayList<LeaderboardRow>(ranks.size());
        long position = offset;
        for (RankedPlayer ranked : ranks) {
            position++;
            Player player = players.get(ranked.playerId());
            if (player != null) {
                result.add(new LeaderboardRow(position, player.username(), ranked.totalScore(),
                        ranked.gamesCompleted(), ranked.lastCompletedAt()));
            }
        }
        return new LeaderboardPage(result, page, size, hasNext, totalPages);
    }

    private void backfillCompletedGames() {
        var existing = mongo.findAll(LeaderboardEntry.class).stream()
                .map(LeaderboardEntry::playerId).collect(Collectors.toSet());
        Map<String, LeaderboardEntry> missing = new HashMap<>();
        try (var completions = mongo.stream(Query.query(Criteria.where("completedAt").ne(null)), Attempt.class)) {
            completions.filter(attempt -> !existing.contains(attempt.playerId())).forEach(attempt ->
                    missing.compute(attempt.playerId(), (id, current) ->
                            (current == null ? LeaderboardEntry.empty(id) : current)
                                    .include(attempt.gameId(), attempt.totalScore(), attempt.completedAt())));
        }
        for (LeaderboardEntry entry : missing.values()) {
            try {
                mongo.insert(entry);
            } catch (DuplicateKeyException concurrentlyCreated) {
                LOG.debug("Leaderboard entry was initialized by a game completion for {}", entry.playerId());
            }
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "The leaderboard is temporarily unavailable.");
    }

    public record LeaderboardPage(List<LeaderboardRow> items, long page, int size, boolean hasNext, long totalPages) {}

    public record LeaderboardRow(long rank, String username, long score, int gamesCompleted, Instant lastCompletedAt) {}
}
