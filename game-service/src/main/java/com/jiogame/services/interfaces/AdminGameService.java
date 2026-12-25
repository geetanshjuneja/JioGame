package com.jiogame.services.interfaces;

import com.jiogame.db.Game;
import java.util.List;

/** Lists and edits game definitions for the administration API. */
public interface AdminGameService {
    List<GameSummary> list();

    Game get(String id);

    Game create(GameDraft draft);

    /** Saves a revision once the previous definition is pinned to legacy attempts. */
    Game update(String id, GameDraft draft);

    record GameDraft(String title, String description, List<Game.Question> questions, Long revision) {}

    record GameSummary(String id, String title) {}
}
