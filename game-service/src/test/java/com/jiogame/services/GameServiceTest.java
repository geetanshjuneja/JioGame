package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.Attempt;
import com.jiogame.db.Game;
import com.jiogame.db.GameCatalogCache;
import com.jiogame.db.QuestionType;
import com.jiogame.dto.AnswerSubmission;
import com.jiogame.services.interfaces.GameCompletionService;
import com.jiogame.services.interfaces.GameService;
import java.time.Instant;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class GameServiceTest {
    private static final Game GAME = new Game("quick-trivia", "Quick Trivia", "Practice", List.of(
            new Game.Question("first", "First question", List.of("No", "Yes"), 1),
            new Game.Question("second", "Second question", List.of("True", "False"), 0)
    ));
    private static final Attempt.Answer FIRST_ANSWER = new Attempt.Answer("first", 1, 10);
    private static final Instant FINISHED = Instant.parse("2026-01-01T12:00:00Z");

    @Mock MongoTemplate mongo;
    @Mock GameCompletionService completion;

    @Test
    void catalogQueriesOneSortedPageAndOnlyLooksUpProgressForItsItems() {
        var second = new Game("other", "Other game", "More practice", GAME.questions());
        var lookAhead = new Game("extra", "Zebra Game", "", GAME.questions());
        when(mongo.find(any(Query.class), eq(Game.class))).thenReturn(List.of(GAME, second, lookAhead));
        var older = new Attempt("older", "player", GAME.id(), null, List.of(), 0, 0, null, Instant.EPOCH);
        when(mongo.find(any(Query.class), eq(Attempt.class)))
                .thenReturn(List.of(active(List.of(FIRST_ANSWER)), older));

        var result = service().catalog("player", 3, 2);

        assertThat(result.page()).isEqualTo(3);
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.hasNext()).isTrue();
        assertThat(result.items()).containsExactly(
                new GameService.GameView(GAME.id(), GAME.title(), GAME.description(), 2, 20, 1, true, "attempt", null),
                new GameService.GameView(second.id(), second.title(), second.description(), 2, 20, 0, false, null, null));

        var gamesQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(gamesQuery.capture(), eq(Game.class));
        assertThat(gamesQuery.getValue().getSkip()).isEqualTo(6);
        assertThat(gamesQuery.getValue().getLimit()).isEqualTo(3);
        assertThat(gamesQuery.getValue().getSortObject()).isEqualTo(new Document("title", 1).append("_id", 1));

        var attemptsQuery = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(attemptsQuery.capture(), eq(Attempt.class));
        assertThat(attemptsQuery.getValue().getQueryObject()).containsEntry("playerId", "player")
                .containsEntry("completedAt", null)
                .containsEntry("gameId", new Document("$in", List.of(GAME.id(), second.id())));
        assertThat(attemptsQuery.getValue().getSortObject())
                .isEqualTo(new Document("startedAt", -1).append("_id", -1));
    }

    @Test
    void reusesPageMetadataAcrossPlayersWhileReadingEachPlayersProgress() {
        when(mongo.find(any(Query.class), eq(Game.class))).thenReturn(List.of(GAME));
        when(mongo.find(any(Query.class), eq(Attempt.class)))
                .thenReturn(List.of(active(List.of(FIRST_ANSWER))), List.of());
        var service = service();

        assertThat(service.catalog("player", 0, 4).items().getFirst().answeredCount()).isEqualTo(1);
        assertThat(service.catalog("other-player", 0, 4).items().getFirst().answeredCount()).isZero();

        verify(mongo).find(any(Query.class), eq(Game.class));
        var queries = ArgumentCaptor.forClass(Query.class);
        verify(mongo, times(2)).find(queries.capture(), eq(Attempt.class));
        assertThat(queries.getAllValues()).extracting(query -> query.getQueryObject().getString("playerId"))
                .containsExactly("player", "other-player");
    }

    @Test
    void anEmptyPageHasNoNextPageAndDoesNotLookUpAttempts() {
        when(mongo.find(any(Query.class), eq(Game.class))).thenReturn(List.of());

        var result = service().catalog("player", 10, 4);

        assertThat(result).isEqualTo(new GameService.GamePage(List.of(), 10, 4, false));
        verify(mongo, never()).find(any(Query.class), eq(Attempt.class));
    }

    @ParameterizedTest
    @CsvSource({"-1, 4", "0, 0", "0, 51", "2147483647, 50"})
    void rejectsInvalidPaginationBeforeQueryingMongo(int page, int size) {
        assertStatus(HttpStatus.BAD_REQUEST, () -> service().catalog("player", page, size));
        verifyNoInteractions(mongo);
    }

    @Test
    void startUsesAnUpsertAndReturnsOnlyTheCurrentPublicQuestion() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Attempt.class))).thenReturn(active(List.of(FIRST_ANSWER)));

        var result = service().start("player", GAME.id(), false);

        assertThat(result.nextQuestion())
                .isEqualTo(new GameService.QuestionView("second", "Second question", List.of("True", "False"),
                        QuestionType.SINGLE_CORRECT));
        assertThat(result.totalScore()).isEqualTo(10);
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        var options = ArgumentCaptor.forClass(FindAndModifyOptions.class);
        verify(mongo).findAndModify(query.capture(), update.capture(), options.capture(), eq(Attempt.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("activeKey", "player:quick-trivia");
        assertThat(update.getValue().getUpdateObject()).containsOnlyKeys("$setOnInsert");
        assertThat(update.getValue().getUpdateObject().get("$setOnInsert", Document.class)).doesNotContainKey("_id");
        assertThat(options.getValue().isUpsert() && options.getValue().isReturnNew()).isTrue();
    }

    @Test
    void startResumesTheWinningAttemptAfterAConcurrentStart() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Attempt.class))).thenThrow(new DuplicateKeyException("active attempt exists"));
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(null, active(List.of()));

        assertThat(service().start("player", GAME.id(), false).id()).isEqualTo("attempt");
    }

    @Test
    void resumeSelectsTheNewestUnfinishedAttemptWithoutCreatingOne() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(active(List.of(FIRST_ANSWER)));

        var result = service().start("player", GAME.id(), false);

        assertThat(result.id()).isEqualTo("attempt");
        assertThat(result.totalScore()).isEqualTo(10);
        assertThat(result.nextQuestion().id()).isEqualTo("second");
        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(query.capture(), eq(Attempt.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("playerId", "player")
                .containsEntry("gameId", GAME.id()).containsEntry("completedAt", null);
        assertThat(query.getValue().getSortObject()).isEqualTo(new Document("startedAt", -1).append("_id", -1));
        verify(mongo, never()).insert(any(Attempt.class));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    @Test
    void explicitStartsCreateDistinctZeroScoreAttemptsWithoutChangingPreviousProgress() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.insert(any(Attempt.class))).thenAnswer(call -> {
            Attempt attempt = call.getArgument(0);
            assertThat(attempt.id()).isNull();
            assertThat(attempt.gameSnapshot()).isEqualTo(GAME);
            return new Attempt(new org.bson.types.ObjectId().toHexString(), attempt.playerId(), attempt.gameId(),
                    attempt.activeKey(), attempt.answers(), attempt.nextIndex(), attempt.totalScore(),
                    attempt.completedAt(), attempt.startedAt());
        });
        var service = service();

        var first = service.start("player", GAME.id(), true);
        var second = service.start("player", GAME.id(), true);

        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(second.answers()).isEmpty();
        assertThat(second.totalScore()).isZero();
        assertThat(second.nextQuestion().id()).isEqualTo("first");
        verify(mongo, never()).findOne(any(Query.class), eq(Attempt.class));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    @Test
    void readsExistingAttemptsFromTheirPinnedDefinition() {
        var attempt = new Attempt("attempt", "player", GAME.id(), null,
                List.of(), 0, 0, null, Instant.EPOCH, GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(attempt);

        var view = service().getAttempt("player", "attempt");

        assertThat(view.nextQuestion().id()).isEqualTo("first");
        assertThat(view.questionCount()).isEqualTo(2);
        verify(mongo, never()).findById(GAME.id(), Game.class);
    }

    @Test
    void rejectsAnUnknownGameBeforeCreatingAnAttempt() {
        assertStatus(HttpStatus.NOT_FOUND, () -> service().start("player", "missing", false));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    @Test
    void looksUpAnAttemptByBothItsIdAndItsOwner() {
        assertStatus(HttpStatus.NOT_FOUND, () -> service().getAttempt("another-player", "attempt"));

        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(query.capture(), eq(Attempt.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("_id", "attempt")
                .containsEntry("playerId", "another-player");
    }

    @ParameterizedTest
    @CsvSource({"1, 10", "0, 0"})
    void scoresAnAnswerAndAdvancesOnlyIfTheExpectedQuestionIsStillCurrent(int option, int points) {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(active(List.of()));
        var answer = new Attempt.Answer("first", option, points);
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Attempt.class))).thenReturn(active(List.of(answer)));

        var result = service().answer("player", "attempt", single("first", option));

        assertThat(result.totalScore()).isEqualTo(points);
        assertThat(result.answers()).containsExactly(answer);
        assertThat(result.nextQuestion().id()).isEqualTo("second");
        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        verify(mongo).findAndModify(query.capture(), update.capture(), any(FindAndModifyOptions.class), eq(Attempt.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("nextIndex", 0)
                .containsEntry("playerId", "player");
        var changes = update.getValue().getUpdateObject();
        assertThat(changes.get("$inc", Document.class)).containsEntry("nextIndex", 1).containsEntry("totalScore", points);
        assertThat(changes.get("$push", Document.class)).containsEntry("answers", answer);
    }

    @Test
    void completingTheFinalQuestionClosesTheAttemptAndReleasesTheActiveSlot() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(active(List.of(FIRST_ANSWER)));
        var finalAnswer = new Attempt.Answer("second", 0, 10);
        var completed = new Attempt("attempt", "player", GAME.id(), null,
                List.of(FIRST_ANSWER, finalAnswer), 2, 20, FINISHED, Instant.EPOCH);
        when(completion.complete(any(Query.class), any(Update.class)))
                .thenReturn(completed);

        var result = service().answer("player", "attempt", single("second", 0));

        assertThat(result.completed()).isTrue();
        assertThat(result.nextQuestion()).isNull();
        assertThat(result.totalScore()).isEqualTo(20);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(completion).complete(any(Query.class), update.capture());
        var changes = update.getValue().getUpdateObject();
        assertThat(changes.get("$set", Document.class).get("completedAt")).isInstanceOf(Instant.class);
        assertThat(changes.get("$unset", Document.class)).containsKey("activeKey");
    }

    @Test
    void rejectsOutOfOrderAndInvalidOptionsWithoutWriting() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(active(List.of()));
        var service = service();

        assertStatus(HttpStatus.CONFLICT, () -> service.answer("player", "attempt", single("second", 0)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.answer("player", "attempt", single("first", 2)));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    @Test
    void rejectsMissingOrConflictingAnswersBeforeReadingTheDatabase() {
        var service = service();
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.answer("player", "attempt", single(null, 0)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.answer("player", "attempt", single("first", null)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.answer("player", "attempt", single("first", -1)));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.answer("player", "attempt",
                new AnswerSubmission("first", 0, List.of(0), null)));
        verifyNoInteractions(mongo);
    }

    @Test
    void returnsTheSavedScoreForAnExactRetryAndRejectsAChangedAnswer() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(active(List.of(FIRST_ANSWER)));
        var service = service();

        assertThat(service.answer("player", "attempt", single("first", 1)).totalScore()).isEqualTo(10);
        assertStatus(HttpStatus.CONFLICT, () -> service.answer("player", "attempt", single("first", 0)));
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    @Test
    void reReadsTheStoredScoreWhenAnIdenticalSubmissionWinsTheRace() {
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(GAME);
        when(mongo.findOne(any(Query.class), eq(Attempt.class)))
                .thenReturn(active(List.of()), active(List.of(FIRST_ANSWER)));

        var result = service().answer("player", "attempt", single("first", 1));

        assertThat(result.totalScore()).isEqualTo(10);
        assertThat(result.answers()).containsExactly(FIRST_ANSWER);
    }

    @Test
    void numericRetryWithEquivalentDecimalKeepsTheSavedScore() {
        var numeric = new Game(GAME.id(), GAME.title(), GAME.description(), List.of(
                new Game.Question("decimal", "Add 1.25 and 1.25", List.of(), null,
                        QuestionType.EQUALITY_MATCH, null, "2.5")));
        var previous = new Attempt.Answer("decimal", null, 10, null, "2.5");
        var completed = new Attempt("attempt", "player", GAME.id(), null,
                List.of(previous), 1, 10, FINISHED, Instant.EPOCH);
        when(mongo.findById(GAME.id(), Game.class)).thenReturn(numeric);
        when(mongo.findOne(any(Query.class), eq(Attempt.class))).thenReturn(completed);

        var result = service().answer("player", "attempt",
                new AnswerSubmission("decimal", null, null, "2.50"));

        assertThat(result.totalScore()).isEqualTo(10);
        assertThat(result.answers()).containsExactly(previous);
        verify(mongo, never()).findAndModify(any(Query.class), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Attempt.class));
    }

    private static AnswerSubmission single(String questionId, Integer selectedOption) {
        return new AnswerSubmission(questionId, selectedOption, null, null);
    }

    private static Attempt active(List<Attempt.Answer> answers) {
        int points = answers.stream().mapToInt(Attempt.Answer::points).sum();
        return new Attempt("attempt", "player", GAME.id(), "player:quick-trivia",
                answers, answers.size(), points, null, Instant.EPOCH.plusSeconds(1));
    }

    private static void assertStatus(HttpStatus status, Runnable operation) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(operation::run)
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(status));
    }

    private GameService service() {
        return new GameServiceImpl(mongo, completion, new GameCatalogCache(mongo));
    }
}
