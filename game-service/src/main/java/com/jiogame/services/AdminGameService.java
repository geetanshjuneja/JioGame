package com.jiogame.services;

import com.jiogame.db.Attempt;
import com.jiogame.db.Game;
import com.jiogame.db.GameCatalogCache;
import com.jiogame.db.QuestionType;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Creates and updates game definitions for the admin editor. */
@Service
public class AdminGameService {
    private final MongoTemplate mongo;
    private final GameCatalogCache catalogCache;

    AdminGameService(MongoTemplate mongo, GameCatalogCache catalogCache) {
        this.mongo = mongo;
        this.catalogCache = catalogCache;
    }

    public List<GameSummary> list() {
        var query = new Query().with(Sort.by("title", "_id"));
        query.fields().include("title");
        return mongo.find(query, Game.class).stream().map(game -> new GameSummary(game.id(), game.title())).toList();
    }

    public Game get(String id) {
        Game game = mongo.findById(id, Game.class);
        if (game == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Game not found.");
        }
        return game;
    }

    public Game create(GameDraft draft) {
        Game saved = mongo.insert(definition(UUID.randomUUID().toString(), draft, 1L));
        catalogCache.invalidate();
        return saved;
    }

    /** Saves a revision once the previous definition is pinned to legacy attempts. */
    public Game update(String id, GameDraft draft) {
        Game current = get(id);
        if (!Objects.equals(current.revision(), draft.revision())) {
            throw staleEdit();
        }

        long revision = current.revision() == null ? 1L : current.revision() + 1;
        Game edited = definition(id, draft, revision);
        var legacyAttempts = Query.query(Criteria.where("gameId").is(id).and("gameSnapshot").isNull());
        mongo.updateMulti(legacyAttempts, new Update().set("gameSnapshot", current), Attempt.class);

        var expected = Query.query(Criteria.where("_id").is(id).and("revision").is(current.revision()));
        var changes = new Update().set("title", edited.title()).set("description", edited.description())
                .set("questions", edited.questions()).set("revision", edited.revision());
        Game saved = mongo.findAndModify(expected, changes, FindAndModifyOptions.options().returnNew(true), Game.class);
        if (saved == null) {
            throw staleEdit();
        }
        catalogCache.invalidate();
        return saved;
    }

    private Game definition(String id, GameDraft draft, long revision) {
        String title = requiredText(draft.title(), 120, "Game title");
        String description = requiredText(draft.description(), 500, "Game description");
        var questions = draft.questions();
        if (questions == null || questions.isEmpty() || questions.size() > 50) {
            throw invalid("Include between 1 and 50 questions.");
        }
        var normalized = IntStream.range(0, questions.size())
                .mapToObj(index -> question(questions.get(index), "Question " + (index + 1))).toList();
        if (normalized.stream().map(Game.Question::id).distinct().count() != normalized.size()) {
            throw invalid("Question IDs must be unique within a game.");
        }
        return new Game(id, title, description, normalized, revision);
    }

    private Game.Question question(Game.Question question, String label) {
        if (question == null) {
            throw invalid(label + " is missing.");
        }
        String id = question.id() == null ? UUID.randomUUID().toString() : question.id();
        if (!id.matches("[a-zA-Z0-9_-]{1,80}")) {
            throw invalid(label + " has an invalid ID.");
        }

        String prompt = requiredText(question.prompt(), 500, label + " prompt");
        QuestionType type = question.format();
        if (type == QuestionType.EQUALITY_MATCH) {
            String value = question.expectedValue() == null ? null : question.expectedValue().strip();
            if (!QuestionType.acceptsNumber(value)) {
                throw invalid(label + " needs an integer or decimal answer.");
            }
            return new Game.Question(id, prompt, List.of(), null, type, null, value);
        }

        List<String> options = type == QuestionType.TRUE_FALSE ? List.of("True", "False") : options(question, label);
        if (type == QuestionType.MULTI_CORRECT) {
            var correct = question.correctOptions();
            if (correct == null || correct.size() < 2 || correct.size() > options.size()
                    || correct.stream().anyMatch(option -> !validOption(option, options))
                    || new HashSet<>(correct).size() != correct.size()) {
                throw invalid(label + " needs at least two distinct correct options.");
            }
            return new Game.Question(id, prompt, options, null, type, List.copyOf(correct), null);
        }

        if (!validOption(question.correctOption(), options)) {
            throw invalid(label + " needs a correct option.");
        }
        return new Game.Question(id, prompt, options, question.correctOption(), type, null, null);
    }

    private List<String> options(Game.Question question, String label) {
        var options = question.options();
        if (options == null || options.size() < 2 || options.size() > 8) {
            throw invalid(label + " needs between 2 and 8 options.");
        }
        var normalized = options.stream().map(option -> requiredText(option, 160, label + " option")).toList();
        if (new HashSet<>(normalized).size() != normalized.size()) {
            throw invalid(label + " needs distinct options.");
        }
        return normalized;
    }

    private boolean validOption(Integer index, List<String> options) {
        return index != null && index >= 0 && index < options.size();
    }

    private String requiredText(String value, int maxLength, String label) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > maxLength) {
            throw invalid(label + " must contain 1–" + maxLength + " characters.");
        }
        return text;
    }

    private ResponseStatusException invalid(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }

    private ResponseStatusException staleEdit() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This game has changed. Reopen it and try again.");
    }

    public record GameDraft(String title, String description, List<Game.Question> questions, Long revision) {}

    public record GameSummary(String id, String title) {}
}
