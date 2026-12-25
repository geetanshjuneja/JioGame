package com.jiogame.services.interfaces;

import com.jiogame.db.Attempt;
import com.jiogame.db.QuestionType;
import com.jiogame.dto.AnswerSubmission;
import java.util.List;

/** Provides the game catalog, attempts, and scoring operations. */
public interface GameService {
    /** Lists one page of games with unfinished progress for those games. */
    GamePage catalog(String playerId, int page, int size);

    /** Starts a fresh attempt on request, or resumes the newest unfinished attempt when available. */
    AttemptView start(String playerId, String gameId, boolean startNew);

    /** Loads a playthrough owned by the given player. */
    AttemptView getAttempt(String playerId, String attemptId);

    /**
     * Scores the current question and advances the attempt in one conditional write.
     * An identical retry returns saved progress without scoring twice.
     */
    AttemptView answer(String playerId, String attemptId, AnswerSubmission submission);

    record GamePage(List<GameView> items, int page, int size, boolean hasNext) {}

    record GameView(String id, String title, String description, int questionCount, int maxScore,
                    int answeredCount, boolean inProgress, String ongoingAttemptId, Integer ongoingQuestionCount) {}

    /** Public question data with the prompt and answer choices. */
    record QuestionView(String id, String prompt, List<String> options, QuestionType type) {}

    record AttemptView(String id, String gameId, String title, int questionCount, int maxScore,
                       int totalScore, List<Attempt.Answer> answers, QuestionView nextQuestion,
                       boolean completed) {}
}
