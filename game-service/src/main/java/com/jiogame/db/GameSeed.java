package com.jiogame.db;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Loads bundled game definitions and inserts games that are missing from MongoDB. */
@Component
class GameSeed implements ApplicationRunner {
    private static final String GAME_FILES = "classpath*:games/*.json";

    private final MongoTemplate mongo;
    private final ObjectMapper json;
    private final ResourcePatternResolver resources;
    private final GameCatalogCache catalogCache;

    GameSeed(MongoTemplate mongo, ObjectMapper json, ResourcePatternResolver resources, GameCatalogCache catalogCache) {
        this.mongo = mongo;
        this.json = json;
        this.resources = resources;
        this.catalogCache = catalogCache;
    }

    @Override
    public void run(ApplicationArguments arguments) throws IOException {
        for (Game game : loadGames()) {
            mongo.upsert(Query.query(Criteria.where(MongoFields.ID).is(game.id())),
                    new Update().setOnInsert(Game.TITLE, game.title())
                            .setOnInsert(Game.DESCRIPTION, game.description())
                            .setOnInsert(Game.QUESTIONS, game.questions()), Game.class);
        }
        catalogCache.invalidate();
    }

    private List<Game> loadGames() throws IOException {
        Resource[] files = resources.getResources(GAME_FILES);
        if (files.length == 0) {
            throw new IllegalStateException("No game seed files found at " + GAME_FILES);
        }

        var games = new ArrayList<Game>(files.length);
        var ids = new HashSet<String>();
        for (Resource file : files) {
            Game game = readGame(file);
            if (!ids.add(game.id())) {
                throw new IllegalStateException("Duplicate game ID " + game.id() + " in " + file.getDescription());
            }
            games.add(game);
        }
        return games;
    }

    private Game readGame(Resource file) {
        try (var input = file.getInputStream()) {
            var game = json.readValue(input, Game.class);
            if (game == null || !StringUtils.hasText(game.id()) || !StringUtils.hasText(game.title())
                    || !StringUtils.hasText(game.description()) || game.questions() == null || game.questions().isEmpty()) {
                throw new IllegalStateException("Missing game fields in " + file.getDescription());
            }
            return game;
        } catch (IOException | JacksonException failure) {
            throw new IllegalStateException("Could not read game seed " + file.getDescription(), failure);
        }
    }
}
