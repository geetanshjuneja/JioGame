package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.base.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

@ExtendWith(MockitoExtension.class)
class GameCatalogCacheTest {
    @Mock MongoTemplate mongo;

    @Test
    void cachesPagesByOffsetAndSizeAndExpiresThemAfterThirtySeconds() {
        var time = new AtomicLong();
        var cache = new GameCatalogCache(mongo, new Ticker() {
            @Override
            public long read() {
                return time.get();
            }
        });
        when(mongo.find(any(Query.class), eq(Game.class))).thenReturn(List.of(game("Original")));

        var page = cache.page(0, 4);
        assertThat(cache.page(0, 4)).isSameAs(page);
        assertThat(cache.page(0, 2)).isNotSameAs(page);
        assertThat(cache.page(4, 4)).isNotSameAs(page);
        verify(mongo, times(3)).find(any(Query.class), eq(Game.class));

        time.addAndGet(Duration.ofSeconds(30).toNanos());
        assertThat(cache.page(0, 4)).isNotSameAs(page);
        verify(mongo, times(4)).find(any(Query.class), eq(Game.class));
    }

    @Test
    void invalidationKeepsAConcurrentOldReadFromRepopulatingTheCache() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(mongo.find(any(Query.class), eq(Game.class))).thenAnswer(call -> {
            entered.countDown();
            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
            return List.of(game("Original"));
        }).thenReturn(List.of(game("Edited")));
        var cache = new GameCatalogCache(mongo);

        try (var reader = Executors.newSingleThreadExecutor()) {
            try {
                var inFlight = reader.submit(() -> cache.page(0, 4));
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                cache.invalidate();
                assertThat(cache.page(0, 4).items()).extracting(GameCatalogCache.GameMetadata::title)
                        .containsExactly("Edited");
                release.countDown();
                assertThat(inFlight.get(5, TimeUnit.SECONDS).items()).extracting(GameCatalogCache.GameMetadata::title)
                        .containsExactly("Original");
                assertThat(cache.page(0, 4).items()).extracting(GameCatalogCache.GameMetadata::title)
                        .containsExactly("Edited");
                verify(mongo, times(2)).find(any(Query.class), eq(Game.class));
            } finally {
                release.countDown();
            }
        }
    }

    private Game game(String title) {
        return new Game("game", title, "Practice", List.of(new Game.Question("q", "Pick B", List.of("A", "B"), 1)));
    }
}
