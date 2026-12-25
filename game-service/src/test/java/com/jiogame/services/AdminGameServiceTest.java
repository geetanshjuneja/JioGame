package com.jiogame.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.Attempt;
import com.jiogame.db.Game;
import com.jiogame.db.GameCatalogCache;
import com.jiogame.db.QuestionType;
import com.jiogame.services.interfaces.AdminGameService.GameDraft;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AdminGameServiceTest {
    private static final Game.Question FIRST = new Game.Question("first", "Pick B", List.of("A", "B"), 1);
    private static final Game CURRENT = new Game("game", "Original", "Practice", List.of(FIRST));
    private static final GameDraft EDIT = new GameDraft("Edited", "Practice", List.of(FIRST), null);

    @Mock MongoTemplate mongo;
    @Mock GameCatalogCache catalogCache;

    @Test
    void createsAGameAndNormalizesNumericQuestionData() {
        var numeric = new Game.Question(null, "What is two plus two?", List.of(), null,
                QuestionType.EQUALITY_MATCH, null, " 4.0 ");
        when(mongo.insert(any(Game.class))).thenAnswer(call -> call.getArgument(0));

        Game stored = new AdminGameServiceImpl(mongo, catalogCache).create(new GameDraft(" New ", " Practice ", List.of(numeric), null));

        var ordered = inOrder(mongo, catalogCache);
        ordered.verify(mongo).insert(any(Game.class));
        ordered.verify(catalogCache).invalidate();
        assertThat(stored.id()).isNotBlank();
        assertThat(stored.revision()).isEqualTo(1L);
        assertThat(stored.title()).isEqualTo("New");
        assertThat(stored.questions()).singleElement().satisfies(question -> {
            assertThat(question.id()).isNotBlank();
            assertThat(question.expectedValue()).isEqualTo("4.0");
        });
    }

    @Test
    void rejectsAnInvalidAnswerKeyBeforeWriting() {
        var bad = new Game.Question("bad", "Pick C", List.of("A", "B"), 2);
        var service = new AdminGameServiceImpl(mongo, catalogCache);
        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> service.create(new GameDraft("New", "Practice", List.of(bad), null)))
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(mongo, catalogCache);
    }

    @Test
    void pinsLegacyAttemptsBeforeTheConditionalGameUpdate() {
        when(mongo.findById("game", Game.class)).thenReturn(CURRENT);
        var saved = new Game("game", "Edited", "Practice", List.of(FIRST), 1L);
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
                eq(Game.class))).thenReturn(saved);

        assertThat(new AdminGameServiceImpl(mongo, catalogCache).update("game", EDIT)).isEqualTo(saved);

        var snapshots = ArgumentCaptor.forClass(Query.class);
        var snapshotUpdate = ArgumentCaptor.forClass(UpdateDefinition.class);
        var expected = ArgumentCaptor.forClass(Query.class);
        var ordered = inOrder(mongo, catalogCache);
        ordered.verify(mongo).updateMulti(snapshots.capture(), snapshotUpdate.capture(), eq(Attempt.class));
        ordered.verify(mongo).findAndModify(expected.capture(), any(UpdateDefinition.class),
                any(FindAndModifyOptions.class), eq(Game.class));
        ordered.verify(catalogCache).invalidate();
        assertThat(snapshots.getValue().getQueryObject()).containsEntry("gameId", "game").containsEntry("gameSnapshot", null);
        assertThat(snapshotUpdate.getValue().getUpdateObject().get("$set", org.bson.Document.class))
                .containsEntry("gameSnapshot", CURRENT);
        assertThat(expected.getValue().getQueryObject()).containsEntry("_id", "game").containsEntry("revision", null);
    }

    @Test
    void rejectsAnEditBasedOnAnOlderRevision() {
        when(mongo.findById("game", Game.class)).thenReturn(new Game("game", "Edited", "Practice", List.of(FIRST), 1L));
        assertThatExceptionOfType(ResponseStatusException.class)
                .isThrownBy(() -> new AdminGameServiceImpl(mongo, catalogCache).update("game", EDIT))
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verifyNoInteractions(catalogCache);
    }
}
