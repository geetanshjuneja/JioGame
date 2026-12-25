package com.jiogame.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jiogame.db.Game;
import com.jiogame.db.Player;
import com.jiogame.filters.ApiAuthenticationFilter;
import com.jiogame.services.interfaces.AdminGameService;
import com.jiogame.services.interfaces.AdminGameService.GameDraft;
import com.jiogame.services.interfaces.AdminGameService.GameSummary;
import com.jiogame.services.interfaces.AuthService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AdminGameControllerTest {
    private static final String URL = "/api/admin/games";
    private static final String DRAFT = """
            {"title":"New game","description":"Practice","questions":[
              {"prompt":"Pick B","type":"SINGLE_CORRECT","options":["A","B"],"correctOption":1}
            ]}
            """;
    private static final Game GAME = new Game("game", "New game", "Practice",
            List.of(new Game.Question("first", "Pick B", List.of("A", "B"), 1)), 1L);

    @Mock AuthService auth;
    @Mock AdminGameService games;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AdminGameController(games))
                .setControllerAdvice(new ApiErrors())
                .addFilter(new ApiAuthenticationFilter(auth, JsonMapper.builder().build()), "/api/*").build();
    }

    @Test
    void restrictsTheEditorAndItsAnswerKeysToAdministrators() throws Exception {
        when(auth.findSignedInPlayer("player")).thenReturn(new Player("id", "Player", Instant.EPOCH, null, null));
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).cookie(cookie("player"))).andExpect(status().isForbidden());
        mvc.perform(get(URL + "/game").cookie(cookie("player"))).andExpect(status().isForbidden());
        mvc.perform(post(URL).cookie(cookie("player")).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isForbidden());
        mvc.perform(put(URL + "/game").cookie(cookie("player")).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isForbidden());
        verifyNoInteractions(games);
    }

    @Test
    void adminCanListReadCreateAndUpdateDefinitions() throws Exception {
        when(auth.findSignedInPlayer("admin")).thenReturn(new Player("id", "Admin", Instant.EPOCH, null, null, true));
        when(games.list()).thenReturn(List.of(new GameSummary("game", "New game")));
        when(games.get("game")).thenReturn(GAME);
        when(games.create(any(GameDraft.class))).thenReturn(GAME);
        when(games.update(eq("game"), any(GameDraft.class))).thenReturn(GAME);
        mvc.perform(get(URL).cookie(cookie("admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("New game"));
        mvc.perform(get(URL + "/game").cookie(cookie("admin"))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.questions[0].correctOption").value(1));
        mvc.perform(post(URL).cookie(cookie("admin")).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isCreated()).andExpect(header().string("Location", URL + "/game"));
        mvc.perform(put(URL + "/game").cookie(cookie("admin")).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(1));
    }

    private Cookie cookie(String value) {
        return new Cookie(AuthService.SESSION_COOKIE, value);
    }
}
