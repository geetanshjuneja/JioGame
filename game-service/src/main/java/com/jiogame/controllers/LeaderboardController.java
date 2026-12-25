package com.jiogame.controllers;

import com.jiogame.services.interfaces.LeaderboardService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Serves the platform-wide ranking to signed-in players. */
@RestController
class LeaderboardController {
    private final LeaderboardService leaderboard;

    LeaderboardController(LeaderboardService leaderboard) {
        this.leaderboard = leaderboard;
    }

    @GetMapping(value = ApiPaths.LEADERBOARD, params = {"!page", "!size"})
    ResponseEntity<List<LeaderboardService.LeaderboardRow>> top100() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(leaderboard.top100());
    }

    @GetMapping(ApiPaths.LEADERBOARD)
    ResponseEntity<LeaderboardService.LeaderboardPage> page(@RequestParam(defaultValue = "0") long page,
                                                              @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(leaderboard.page(page, size));
    }
}
