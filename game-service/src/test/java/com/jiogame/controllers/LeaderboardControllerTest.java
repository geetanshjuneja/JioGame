package com.jiogame.controllers;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jiogame.db.Player;
import com.jiogame.filters.ApiAuthenticationFilter;
import com.jiogame.services.interfaces.AuthService;
import com.jiogame.services.interfaces.LeaderboardService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class LeaderboardControllerTest {
    @Mock AuthService auth;
    @Mock LeaderboardService leaderboard;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new LeaderboardController(leaderboard))
                .addFilter(new ApiAuthenticationFilter(auth, JsonMapper.builder().build()), "/api/*").build();
    }

    @Test
    void servesRankAndScoreToSignedInPlayers() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(new Player("p", "Player", Instant.EPOCH, null, null));
        when(leaderboard.top100()).thenReturn(List.of(
                new LeaderboardService.LeaderboardRow(1, "Leader", 90, 2, Instant.EPOCH)));

        mvc.perform(get("/api/leaderboard").cookie(new Cookie(AuthService.SESSION_COOKIE, "session")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$[0].rank").value(1))
                .andExpect(jsonPath("$[0].username").value("Leader"))
                .andExpect(jsonPath("$[0].score").value(90))
                .andExpect(jsonPath("$[0].gamesCompleted").value(2));
    }

    @Test
    void servesTheRequestedPageWithTheDefaultSize() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(new Player("p", "Player", Instant.EPOCH, null, null));
        when(leaderboard.page(1, 10)).thenReturn(new LeaderboardService.LeaderboardPage(List.of(
                new LeaderboardService.LeaderboardRow(11, "Player", 50, 1, Instant.EPOCH)), 1, 10, true, 4));

        mvc.perform(get("/api/leaderboard").param("page", "1").cookie(new Cookie(AuthService.SESSION_COOKIE, "session")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.items[0].rank").value(11))
                .andExpect(jsonPath("$.items[0].username").value("Player"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.totalPages").value(4));
    }

    @Test
    void rejectsRequestsWithoutASession() throws Exception {
        mvc.perform(get("/api/leaderboard")).andExpect(status().isUnauthorized());
        verifyNoInteractions(leaderboard);
    }
}
