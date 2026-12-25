package com.jiogame.services.interfaces;

import com.jiogame.db.Attempt;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

/** Commits completed attempts and their leaderboard updates. */
public interface GameCompletionService {
    /** Saves the final answer and queues the leaderboard update if the expected step still matches. */
    Attempt complete(Query expectedStep, Update changes);
}
