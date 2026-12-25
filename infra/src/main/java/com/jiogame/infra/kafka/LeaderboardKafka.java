package com.jiogame.infra.kafka;

/** Shared topic configuration for the leaderboard publisher and consumer. */
public final class LeaderboardKafka {
    public static final String TOPIC = "${jiogame.leaderboard.topic}";

    private LeaderboardKafka() {}
}
