package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.UpdateDefinition;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class GameSeedTest {
    @Mock MongoTemplate mongo;
    @Mock GameCatalogCache catalogCache;

    @Test
    void seedsSevenGamesFromJsonWithoutReplacingExistingGameData() throws Exception {
        new GameSeed(mongo, JsonMapper.builder().build(), new PathMatchingResourcePatternResolver(), catalogCache).run(null);

        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(UpdateDefinition.class);
        var writes = inOrder(mongo, catalogCache);
        writes.verify(mongo, times(7)).upsert(query.capture(), update.capture(), eq(Game.class));
        writes.verify(catalogCache).invalidate();
        var ids = query.getAllValues().stream().map(entry -> entry.getQueryObject().getString("_id")).toList();
        assertThat(ids).containsExactlyInAnyOrder("quick-trivia", "logic-sprint", "mixed-math", "nature-notes", "space-explorer", "world-atlas", "word-play");
        assertThat(update.getAllValues().get(ids.indexOf("mixed-math")).getUpdateObject().get("$setOnInsert", Document.class)
                .getList("questions", Game.Question.class)).extracting(Game.Question::format)
                .contains(QuestionType.TRUE_FALSE, QuestionType.SINGLE_CORRECT,
                        QuestionType.MULTI_CORRECT, QuestionType.EQUALITY_MATCH);
        assertThat(update.getAllValues()).allSatisfy(operation -> {
            Document changes = operation.getUpdateObject();
            assertThat(changes).containsOnlyKeys("$setOnInsert");
            Document fields = changes.get("$setOnInsert", Document.class);
            assertThat(fields.getString("title")).isNotBlank();
            assertThat(fields.getList("questions", Game.Question.class))
                    .hasSize(5).extracting(Game.Question::id).doesNotHaveDuplicates();
            assertThat(fields.getList("questions", Game.Question.class)).allSatisfy(question -> {
                assertThat(question.prompt()).isNotBlank();
                switch (question.format()) {
                    case SINGLE_CORRECT, TRUE_FALSE -> {
                        assertThat(question.options()).hasSize(question.format() == QuestionType.TRUE_FALSE ? 2 : 4)
                                .doesNotHaveDuplicates();
                        assertThat(question.correctOption()).isBetween(0, question.options().size() - 1);
                    }
                    case MULTI_CORRECT -> {
                        assertThat(question.options()).hasSize(4).doesNotHaveDuplicates();
                        assertThat(question.correctOptions()).hasSizeGreaterThan(1).doesNotHaveDuplicates()
                                .allSatisfy(option -> assertThat(option).isBetween(0, question.options().size() - 1));
                    }
                    case EQUALITY_MATCH -> {
                        assertThat(question.options()).isEmpty();
                        assertThat(question.expectedValue()).matches("[0-9]+(\\.[0-9]+)?");
                    }
                }
            });
        });
    }

    @Test
    void rejectsMalformedFilesBeforeWritingAnyGames() throws Exception {
        var resources = mock(ResourcePatternResolver.class);
        var valid = new PathMatchingResourcePatternResolver().getResource("classpath:games/quick-trivia.json");
        var malformed = new ByteArrayResource("{".getBytes(StandardCharsets.UTF_8), "broken.json");
        when(resources.getResources("classpath*:games/*.json")).thenReturn(new Resource[] {valid, malformed});

        var seeder = new GameSeed(mongo, JsonMapper.builder().build(), resources, catalogCache);
        assertThatThrownBy(() -> seeder.run(null)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("broken.json");
        verifyNoInteractions(mongo, catalogCache);
    }
}
