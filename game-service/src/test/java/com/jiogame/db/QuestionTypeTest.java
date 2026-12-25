package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.jiogame.dto.AnswerSubmission;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class QuestionTypeTest {
    private static final Game.Question MULTIPLE = new Game.Question("multi", "Pick two",
            List.of("A", "B", "C"), null, QuestionType.MULTI_CORRECT, List.of(0, 2), null);
    private static final Game.Question NUMBER = new Game.Question("number", "Enter a number",
            List.of(), null, QuestionType.EQUALITY_MATCH, null, "2.5");

    @Test
    void scoresTrueFalseAndLegacySingleCorrect() {
        var trueFalse = new Game.Question("fact", "A triangle has three sides", List.of("True", "False"),
                0, QuestionType.TRUE_FALSE, null, null);
        var legacy = new Game.Question("legacy", "Pick one", List.of("A", "B"), 1);

        assertThat(trueFalse.format().score(trueFalse, new AnswerSubmission("fact", 0, null, null)).points())
                .isEqualTo(10);
        assertThat(trueFalse.format().score(trueFalse, new AnswerSubmission("fact", 1, null, null)).points())
                .isZero();
        assertThat(legacy.format()).isEqualTo(QuestionType.SINGLE_CORRECT);
        assertThat(legacy.format().score(legacy, new AnswerSubmission("legacy", 1, null, null)).points())
                .isEqualTo(10);
    }

    @Test
    void multipleCorrectRequiresTheExactSetAndNormalizesSelectionOrder() {
        var answer = MULTIPLE.format().score(MULTIPLE, multiple(List.of(2, 0)));
        assertThat(answer.points()).isEqualTo(10);
        assertThat(answer.selectedOptions()).containsExactly(0, 2);
        assertThat(MULTIPLE.format().score(MULTIPLE, multiple(List.of(0, 2)))).isEqualTo(answer);
        assertThat(MULTIPLE.format().score(MULTIPLE, multiple(List.of(0))).points()).isZero();
        assertThat(MULTIPLE.format().score(MULTIPLE, multiple(List.of(0, 1, 2))).points()).isZero();
    }

    @Test
    void rejectsEmptyDuplicateOutOfRangeAndWrongFormatSelections() {
        assertBadRequest(() -> MULTIPLE.format().score(MULTIPLE, multiple(List.of())));
        assertBadRequest(() -> MULTIPLE.format().score(MULTIPLE, multiple(List.of(0, 0))));
        assertBadRequest(() -> MULTIPLE.format().score(MULTIPLE, multiple(List.of(0, 3))));
        assertBadRequest(() -> MULTIPLE.format().score(MULTIPLE, new AnswerSubmission("multi", 0, null, null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.50", " +02.500 ", "2.5"})
    void numericEqualityAcceptsEquivalentDecimalValues(String submitted) {
        var answer = NUMBER.format().score(NUMBER, new AnswerSubmission("number", null, null, submitted));
        assertThat(answer.points()).isEqualTo(10);
        assertThat(answer.value()).isEqualTo("2.5");
    }

    @Test
    void numericEqualityDoesNotRoundAndRejectsNonNumericInput() {
        var wrong = NUMBER.format().score(NUMBER, new AnswerSubmission("number", null, null, "2.5001"));
        assertThat(wrong.points()).isZero();
        assertBadRequest(() -> NUMBER.format().score(NUMBER, new AnswerSubmission("number", null, null, "5/2")));
        assertBadRequest(() -> NUMBER.format().score(NUMBER, new AnswerSubmission("number", null, null, "2+0.5")));
    }

    private static AnswerSubmission multiple(List<Integer> options) {
        return new AnswerSubmission("multi", null, options, null);
    }

    private static void assertBadRequest(Runnable request) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(request::run)
                .satisfies(error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
}
