package com.jiogame.db;

import com.google.common.base.Ticker;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/** Caches shared catalog metadata by page and size. */
@Component
public class GameCatalogCache {
    private static final int MAX_PAGES = 256;
    private static final Duration TTL = Duration.ofSeconds(30);

    private final MongoTemplate mongo;
    private final Ticker ticker;
    private volatile LoadingCache<PageKey, CatalogPage> pages;

    @Autowired
    public GameCatalogCache(MongoTemplate mongo) {
        this(mongo, Ticker.systemTicker());
    }

    GameCatalogCache(MongoTemplate mongo, Ticker ticker) {
        this.mongo = mongo;
        this.ticker = ticker;
        this.pages = newCache();
    }

    public CatalogPage page(long offset, int size) {
        return pages.getUnchecked(new PageKey(offset, size));
    }

    /** Replaces the cache so a read already in flight cannot restore a stale page. */
    public void invalidate() {
        pages = newCache();
    }

    private LoadingCache<PageKey, CatalogPage> newCache() {
        return CacheBuilder.newBuilder().maximumSize(MAX_PAGES).expireAfterWrite(TTL)
                .ticker(ticker).build(CacheLoader.from(this::load));
    }

    private CatalogPage load(PageKey key) {
        var query = new Query().with(Sort.by(Game.TITLE, MongoFields.ID)).skip(key.offset()).limit(key.size() + 1);
        List<Game> found = mongo.find(query, Game.class);
        var items = found.stream().limit(key.size()).map(game -> new GameMetadata(
                game.id(), game.title(), game.description(), game.questions().size(), game.maxScore())).toList();
        return new CatalogPage(items, found.size() > key.size());
    }

    private record PageKey(long offset, int size) {}

    public record CatalogPage(List<GameMetadata> items, boolean hasNext) {}

    public record GameMetadata(String id, String title, String description, int questionCount, int maxScore) {}
}
