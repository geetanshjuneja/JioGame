package com.jiogame.db;

import java.util.List;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Stores a game and its ordered questions, including the server-side answer key. */
@Document("games")
public record Game(@Id String id, String title, String description, List<Question> questions, Long revision) {
    public static final String TITLE = "title";
    public static final String DESCRIPTION = "description";
    public static final String QUESTIONS = "questions";
    public static final String REVISION = "revision";
    public static final int POINTS_PER_ANSWER = 10;

    public Game(String id, String title, String description, List<Question> questions) {
        this(id, title, description, questions, null);
    }

    public int maxScore() {
        return questions.size() * POINTS_PER_ANSWER;
    }

    public record Question(String id, String prompt, List<String> options, Integer correctOption,
                           QuestionType type, List<Integer> correctOptions, String expectedValue) {
        public Question(String id, String prompt, List<String> options, int correctOption) {
            this(id, prompt, options, correctOption, null, null, null);
        }

        /** Games saved before question types were introduced use a single correct option. */
        public QuestionType format() {
            return type == null ? QuestionType.SINGLE_CORRECT : type;
        }
    }
}
