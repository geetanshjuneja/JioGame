package com.jiogame.infra.redis;

import com.jiogame.db.LeaderboardPublishEvent.Ranking;
import java.time.Instant;
import java.util.Locale;

/** Shares Redis keys and the sorted-set member format between the writer and reader. */
public final class LeaderboardRedis {
    public static final String RANKS = "jiogame:{leaderboard}:ranks";
    public static final String PUBLISHED = "jiogame:{leaderboard}:published";
    public static final String READY = "jiogame:{leaderboard}:kafka-ready";

    private LeaderboardRedis() {}

    /** Encodes decreasing score, game count, and finish time, then increasing player ID. */
    public static String member(Ranking ranking) {
        return String.format(Locale.ROOT, "%019d:%010d:%019d:%s",
                Long.MAX_VALUE - ranking.totalScore(), Integer.MAX_VALUE - ranking.gamesCompleted(),
                Long.MAX_VALUE - ranking.lastCompletedAt().toEpochMilli(), ranking.playerId());
    }

    public record RankedPlayer(String playerId, long totalScore, int gamesCompleted, Instant lastCompletedAt) {
        public static RankedPlayer parse(String member) {
            var fields = member.split(":", 4);
            return new RankedPlayer(fields[3], Long.MAX_VALUE - Long.parseLong(fields[0]),
                    Integer.MAX_VALUE - Integer.parseInt(fields[1]),
                    Instant.ofEpochMilli(Long.MAX_VALUE - Long.parseLong(fields[2])));
        }
    }
}
