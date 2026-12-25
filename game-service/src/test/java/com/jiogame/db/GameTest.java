package com.jiogame.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class GameTest {
    @Test
    void maximumScoreDependsOnTheNumberOfQuestions() {
        var question = new Game.Question("q1", "Question", List.of("A", "B"), 0);
        assertThat(new Game("empty", "Empty", "", List.of()).maxScore()).isZero();
        assertThat(new Game("sample", "Sample", "", List.of(question, question)).maxScore()).isEqualTo(20);
    }
}
