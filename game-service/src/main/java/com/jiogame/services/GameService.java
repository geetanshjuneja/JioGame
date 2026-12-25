package com.jiogame.services;

import com.jiogame.db.Attempt;
import com.jiogame.db.Game;
import com.jiogame.db.GameCatalogCache;
import com.jiogame.db.GameCatalogCache.GameMetadata;
import com.jiogame.db.QuestionType;
import com.jiogame.dto.AnswerSubmission;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Manages game attempts, server-side scoring, and progress for the owning player. */
@Service
public class GameService {
    private static final Sort NEWEST_ATTEMPT = Sort.by(Sort.Direction.DESC, "startedAt", "_id");

    private final MongoTemplate mongo;
    private final GameCompletionService completion;
    private final GameCatalogCache catalogCache;

    GameService(MongoTemplate mongo, GameCompletionService completion, GameCatalogCache catalogCache) {
        this.mongo = mongo;
        this.completion = completion;
        this.catalogCache = catalogCache;
    }

    /** Lists one page of games with unfinished progress for those games. */
    public GamePage catalog(String playerId, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use page >= 0 and a size between 1 and 50.");
        }
        long offset = (long) page * size;
        if (offset > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page offset is too large.");
        }

        var metadata = catalogCache.page(offset, size);
        Map<String, Attempt> unfinished = unfinishedAttempts(playerId, metadata.items());
        List<GameView> items = metadata.items().stream().map(game -> {
            Attempt active = unfinished.get(game.id());
            return new GameView(game.id(), game.title(), game.description(), game.questionCount(),
                    game.maxScore(), active == null ? 0 : active.nextIndex(), active != null,
                    active == null ? null : active.id(),
                    active == null || active.gameSnapshot() == null ? null : active.gameSnapshot().questions().size());
        }).toList();
        return new GamePage(items, page, size, metadata.hasNext());
    }

    private Map<String, Attempt> unfinishedAttempts(String playerId, List<GameMetadata> games) {
        if (games.isEmpty()) {
            return Map.of();
        }
        var gameIds = games.stream().map(GameMetadata::id).toList();
        var query = Query.query(unfinishedFor(playerId).and("gameId").in(gameIds)).with(NEWEST_ATTEMPT);
        return mongo.find(query, Attempt.class).stream()
                .collect(Collectors.toMap(Attempt::gameId, Function.identity(), (latest, older) -> latest));
    }

    /** Starts a fresh attempt on request, or resumes the newest unfinished attempt when available. */
    public AttemptView start(String playerId, String gameId, boolean startNew) {
        Game game = getGame(gameId);
        if (startNew) {
            var attempt = new Attempt(null, playerId, gameId, null,
                    List.of(), 0, 0, null, Instant.now(), game);
            return view(game, mongo.insert(attempt));
        }

        var latestQuery = Query.query(unfinishedFor(playerId).and("gameId").is(gameId)).with(NEWEST_ATTEMPT);
        Attempt latest = mongo.findOne(latestQuery, Attempt.class);
        if (latest != null) {
            return view(game, latest);
        }

        String activeKey = playerId + ":" + gameId;
        Query activeQuery = Query.query(Criteria.where("activeKey").is(activeKey));
        var freshAttempt = new Update()
                .setOnInsert("playerId", playerId)
                .setOnInsert("gameId", gameId)
                .setOnInsert("gameSnapshot", game)
                .setOnInsert("answers", List.of())
                .setOnInsert("nextIndex", 0)
                .setOnInsert("totalScore", 0)
                .setOnInsert("startedAt", Instant.now());
        try {
            Attempt attempt = mongo.findAndModify(activeQuery, freshAttempt,
                    FindAndModifyOptions.options().upsert(true).returnNew(true), Attempt.class);
            return view(game, attempt);
        } catch (DuplicateKeyException conflict) {
            Attempt attempt = mongo.findOne(activeQuery, Attempt.class);
            if (attempt == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The game changed. Please try again.");
            }
            return view(game, attempt);
        }
    }

    private Criteria unfinishedFor(String playerId) {
        return Criteria.where("playerId").is(playerId).and("completedAt").isNull();
    }

    /** Loads a playthrough owned by the given player. */
    public AttemptView getAttempt(String playerId, String attemptId) {
        Attempt attempt = ownedAttempt(playerId, attemptId);
        return view(gameFor(attempt), attempt);
    }

    /**
     * Scores the current question and advances the attempt in one conditional write.
     * An identical retry returns saved progress without scoring twice.
     */
    public AttemptView answer(String playerId, String attemptId, AnswerSubmission submission) {
        validateSubmission(submission);
        Attempt attempt = ownedAttempt(playerId, attemptId);
        Game game = gameFor(attempt);
        Attempt.Answer previous = findSavedAnswer(attempt, submission.questionId());
        if (previous != null) {
            Game.Question question = game.questions().stream()
                    .filter(item -> item.id().equals(submission.questionId())).findFirst().orElseThrow();
            return replayAnswer(game, attempt, previous, question.format().score(question, submission));
        }
        if (attempt.completedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This game is already complete.");
        }

        Game.Question question = game.questions().get(attempt.nextIndex());
        if (!question.id().equals(submission.questionId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Answer the current question first.");
        }

        Attempt.Answer scored = question.format().score(question, submission);
        var changes = new Update().push("answers", scored)
                .inc("nextIndex", 1).inc("totalScore", scored.points());
        boolean lastQuestion = attempt.nextIndex() + 1 == game.questions().size();
        if (lastQuestion) {
            changes.set("completedAt", Instant.now()).unset("activeKey");
        }

        Query expectedStep = Query.query(ownership(playerId, attemptId).and("nextIndex").is(attempt.nextIndex()));
        Attempt saved = lastQuestion ? completion.complete(expectedStep, changes)
                : mongo.findAndModify(expectedStep, changes, FindAndModifyOptions.options().returnNew(true), Attempt.class);
        if (saved != null) {
            return view(game, saved);
        }

        Attempt latest = ownedAttempt(playerId, attemptId);
        previous = findSavedAnswer(latest, submission.questionId());
        if (previous != null) {
            return replayAnswer(game, latest, previous, scored);
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Progress changed. Reload to continue.");
    }

    private static void validateSubmission(AnswerSubmission submission) {
        if (submission.questionId() == null || submission.questionId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an answer first.");
        }

        int fields = (submission.selectedOption() == null ? 0 : 1)
                + (submission.selectedOptions() == null ? 0 : 1) + (submission.value() == null ? 0 : 1);
        if (fields != 1 || (submission.selectedOption() != null && submission.selectedOption() < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Submit one answer using the question's format.");
        }
    }

    private Attempt.Answer findSavedAnswer(Attempt attempt, String questionId) {
        return attempt.answers().stream()
                .filter(answer -> answer.questionId().equals(questionId)).findFirst().orElse(null);
    }

    private AttemptView replayAnswer(Game game, Attempt attempt, Attempt.Answer previous, Attempt.Answer scored) {
        if (!Objects.equals(previous.selectedOption(), scored.selectedOption())
                || !Objects.equals(previous.selectedOptions(), scored.selectedOptions())
                || !Objects.equals(previous.value(), scored.value())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This question already has an answer.");
        }
        return view(game, attempt);
    }

    private Attempt ownedAttempt(String playerId, String attemptId) {
        Attempt attempt = mongo.findOne(Query.query(ownership(playerId, attemptId)), Attempt.class);
        if (attempt == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Game attempt not found.");
        }
        return attempt;
    }

    private Criteria ownership(String playerId, String attemptId) {
        return Criteria.where("_id").is(attemptId).and("playerId").is(playerId);
    }

    private Game gameFor(Attempt attempt) {
        if (attempt.gameSnapshot() != null) {
            return attempt.gameSnapshot();
        }
        Game current = getGame(attempt.gameId());
        if (current.revision() != null) {
            // An edit may have pinned this legacy attempt after this request first read it.
            Game pinned = ownedAttempt(attempt.playerId(), attempt.id()).gameSnapshot();
            if (pinned != null) {
                return pinned;
            }
        }
        return current;
    }

    private Game getGame(String gameId) {
        Game game = mongo.findById(gameId, Game.class);
        if (game == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Game not found.");
        }
        return game;
    }

    private AttemptView view(Game game, Attempt attempt) {
        if (attempt.gameSnapshot() != null) {
            game = attempt.gameSnapshot();
        }
        QuestionView next = null;
        if (attempt.completedAt() == null) {
            Game.Question question = game.questions().get(attempt.nextIndex());
            next = new QuestionView(question.id(), question.prompt(), question.options(), question.format());
        }
        return new AttemptView(attempt.id(), game.id(), game.title(), game.questions().size(),
                game.maxScore(), attempt.totalScore(), attempt.answers(), next, attempt.completedAt() != null);
    }

    public record GamePage(List<GameView> items, int page, int size, boolean hasNext) {}

    public record GameView(String id, String title, String description, int questionCount, int maxScore,
                    int answeredCount, boolean inProgress, String ongoingAttemptId, Integer ongoingQuestionCount) {}

    /** Public question data with the prompt and answer choices. */
    public record QuestionView(String id, String prompt, List<String> options, QuestionType type) {}

    public record AttemptView(String id, String gameId, String title, int questionCount, int maxScore,
                       int totalScore, List<Attempt.Answer> answers, QuestionView nextQuestion,
                       boolean completed) {}
}
