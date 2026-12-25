package com.jiogame.leaderboard.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/** Retries failed Redis batches without skipping Kafka offsets. */
@Configuration(proxyBeanMethods = false)
class LeaderboardConsumerConfiguration {
    @Bean
    DefaultErrorHandler leaderboardBatchErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(1000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
