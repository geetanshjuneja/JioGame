package com.jiogame.config;

import com.jiogame.infra.kafka.LeaderboardKafka;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Configures the leaderboard topic, publisher executor, and outbox retries. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class LeaderboardConfiguration {
    @Bean
    NewTopic leaderboardPublishTopic(@Value(LeaderboardKafka.TOPIC) String topic) {
        return TopicBuilder.name(topic).partitions(1).replicas(1).build();
    }

    @Bean(defaultCandidate = false)
    ThreadPoolTaskExecutor leaderboardPublisherExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("leaderboard-publisher-");
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(256);
        return executor;
    }
}
