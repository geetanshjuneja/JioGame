package com.jiogame.controllers;

import com.jiogame.db.Game;
import com.jiogame.filters.CurrentPlayerContext;
import com.jiogame.services.interfaces.AdminGameService;
import com.jiogame.services.interfaces.AdminGameService.GameDraft;
import com.jiogame.services.interfaces.AdminGameService.GameSummary;
import java.net.URI;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes the game editor and its answer keys to signed-in admins. */
@RestController
@RequestMapping(ApiPaths.ADMIN_GAMES)
class AdminGameController {
    private static final String GAME_DETAILS = "/{id}";

    private final AdminGameService games;

    AdminGameController(AdminGameService games) {
        this.games = games;
    }

    @GetMapping
    ResponseEntity<List<GameSummary>> list() {
        CurrentPlayerContext.requireAdmin();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(games.list());
    }

    @GetMapping(GAME_DETAILS)
    ResponseEntity<Game> get(@PathVariable String id) {
        CurrentPlayerContext.requireAdmin();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(games.get(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Game> create(@RequestBody GameDraft draft) {
        CurrentPlayerContext.requireAdmin();
        Game game = games.create(draft);
        return ResponseEntity.created(URI.create(ApiPaths.ADMIN_GAMES + "/" + game.id()))
                .cacheControl(CacheControl.noStore()).body(game);
    }

    @PutMapping(value = GAME_DETAILS, consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Game> update(@PathVariable String id, @RequestBody GameDraft draft) {
        CurrentPlayerContext.requireAdmin();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(games.update(id, draft));
    }
}
