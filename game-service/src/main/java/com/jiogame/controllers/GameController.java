package com.jiogame.controllers;

import com.jiogame.dto.AnswerSubmission;
import com.jiogame.filters.CurrentPlayerContext;
import com.jiogame.services.interfaces.GameService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Exposes the game catalog and playthrough API for the signed-in player. */
@RestController
@RequestMapping(ApiPaths.ROOT)
class GameController {
    private final GameService gameService;

    GameController(GameService games) {
        this.gameService = games;
    }

    @GetMapping("/games")
    GameService.GamePage catalog(@RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "4") int size) {
        return gameService.catalog(CurrentPlayerContext.requirePlayerId(), page, size);
    }

    @PostMapping("/games/{gameId}/attempts")
    GameService.AttemptView start(@PathVariable String gameId, @RequestParam(defaultValue = "false") boolean startNew) {
        return gameService.start(CurrentPlayerContext.requirePlayerId(), gameId, startNew);
    }

    @GetMapping("/attempts/{attemptId}")
    GameService.AttemptView attempt(@PathVariable String attemptId) {
        return gameService.getAttempt(CurrentPlayerContext.requirePlayerId(), attemptId);
    }

    @PostMapping(value = "/attempts/{attemptId}/answers", consumes = MediaType.APPLICATION_JSON_VALUE)
    GameService.AttemptView answer(@PathVariable String attemptId, @RequestBody AnswerSubmission body) {
        return gameService.answer(CurrentPlayerContext.requirePlayerId(), attemptId, body);
    }
}
