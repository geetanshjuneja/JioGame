package com.jiogame.services.interfaces;

import java.time.Instant;
import java.util.List;

/** Reads ranked players for the leaderboard API. */
public interface LeaderboardService {
    List<LeaderboardRow> top100();

    /** Reads the requested rank range and counts pages across the full sorted set. */
    LeaderboardPage page(long page, int size);

    record LeaderboardPage(List<LeaderboardRow> items, long page, int size, boolean hasNext, long totalPages) {}

    record LeaderboardRow(long rank, String username, long score, int gamesCompleted, Instant lastCompletedAt) {}
}
