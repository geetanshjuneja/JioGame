package com.jiogame.controllers;

import com.jiogame.services.LeaderboardService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Serves the platform-wide ranking to signed-in players. */
@RestController
class LeaderboardController {
    private final LeaderboardService leaderboard;

    LeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping("/api/leaderboard")
    ResponseEntity<List<LeaderboardService.LeaderboardRow>> top100() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(leaderboard.top100());
    }
}
