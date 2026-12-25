package com.jiogame.leaderboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Runs the Kafka leaderboard listener as a standalone worker. */
@SpringBootApplication
public class LeaderboardConsumerApplication {
    public static void main(String[] args) {
        SpringApplication.run(LeaderboardConsumerApplication.class, args);
    }
}
