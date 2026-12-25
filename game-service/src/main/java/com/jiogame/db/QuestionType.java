package com.jiogame.db;

import com.jiogame.dto.AnswerSubmission;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Determines how an answer is entered and scored. */
public enum QuestionType {
    TRUE_FALSE {
        @Override
        public Attempt.Answer score(Game.Question question, AnswerSubmission submission) {
            return SINGLE_CORRECT.score(question, submission);
        }
    },
    SINGLE_CORRECT {
        @Override
        public Attempt.Answer score(Game.Question question, AnswerSubmission submission) {
            Integer option = submission.selectedOption();
            if (!validOption(question, option)) {
                throw invalid("Choose one of the available answers.");
            }
            return new Attempt.Answer(question.id(), option, points(option.equals(question.correctOption())));
        }
    },
    MULTI_CORRECT {
        @Override
        public Attempt.Answer score(Game.Question question, AnswerSubmission submission) {
            List<Integer> options = submission.selectedOptions();
            if (options == null || options.isEmpty() || options.size() > question.options().size()
                    || options.stream().anyMatch(option -> !validOption(question, option))
                    || new HashSet<>(options).size() != options.size()) {
                throw invalid("Choose one or more different options from the list.");
            }
            List<Integer> selected = options.stream().sorted().toList();
            boolean correct = new HashSet<>(selected).equals(new HashSet<>(question.correctOptions()));
            return new Attempt.Answer(question.id(), null, points(correct), selected, null);
        }
    },
    EQUALITY_MATCH {
        @Override
        public Attempt.Answer score(Game.Question question, AnswerSubmission submission) {
            String submitted = submission.value();
            String value = submitted == null ? "" : submitted.strip();
            if (!acceptsNumber(value)) {
                throw invalid("Enter a number, such as 4 or 2.5.");
            }
            var number = new BigDecimal(value);
            boolean correct = number.compareTo(new BigDecimal(question.expectedValue())) == 0;
            return new Attempt.Answer(question.id(), null, points(correct), null,
                    number.stripTrailingZeros().toPlainString());
        }
    };

    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

    /** Validates the format-specific input and returns the normalized answer with its points. */
    public abstract Attempt.Answer score(Game.Question question, AnswerSubmission submission);

    /** Accepts the decimal syntax used by numeric questions and their answer keys. */
    public static boolean acceptsNumber(String value) {
        return value != null && value.length() <= 80 && DECIMAL.matcher(value).matches();
    }

    private static boolean validOption(Game.Question question, Integer option) {
        return option != null && option >= 0 && option < question.options().size();
    }

    private static int points(boolean correct) {
        return correct ? Game.POINTS_PER_ANSWER : 0;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
