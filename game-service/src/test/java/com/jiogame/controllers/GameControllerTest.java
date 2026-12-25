package com.jiogame.controllers;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jiogame.db.Attempt;
import com.jiogame.db.Player;
import com.jiogame.db.QuestionType;
import com.jiogame.dto.AnswerSubmission;
import com.jiogame.filters.ApiAuthenticationFilter;
import com.jiogame.services.interfaces.AuthService;
import com.jiogame.services.interfaces.GameService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class GameControllerTest {
    private static final Cookie COOKIE = new Cookie(AuthService.SESSION_COOKIE, "session");
    private static final Player PLAYER = new Player("owner", "GamePlayer", Instant.EPOCH, "gameplayer", "hash");
    private static final GameService.AttemptView ATTEMPT = new GameService.AttemptView(
            "attempt", "quick-trivia", "Quick Trivia", 2, 20, 10,
            List.of(new Attempt.Answer("first", 1, 10)),
            new GameService.QuestionView("second", "Next question", List.of("True", "False"), QuestionType.TRUE_FALSE), false);

    @Mock AuthService auth;
    @Mock GameService games;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new GameController(games))
                .setControllerAdvice(new ApiErrors())
                .addFilter(new ApiAuthenticationFilter(auth, JsonMapper.builder().build()), "/api/*").build();
    }

    @Test
    void catalogUsesPlayerFromTheSession() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.catalog("owner", 0, 4)).thenReturn(new GameService.GamePage(
                List.of(new GameService.GameView("quick-trivia", "Quick Trivia", "Practice", 2, 20, 1, true, "attempt", null)),
                0, 4, false));

        mvc.perform(get("/api/games").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].title").value("Quick Trivia"))
                .andExpect(jsonPath("$.items[0].answeredCount").value(1))
                .andExpect(jsonPath("$.items[0].ongoingAttemptId").value("attempt"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(4))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void readsPageAndSizeFromTheQueryString() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.catalog("owner", 2, 8)).thenReturn(new GameService.GamePage(List.of(), 2, 8, false));

        mvc.perform(get("/api/games").queryParam("page", "2").queryParam("size", "8").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(8));
    }

    @Test
    void anUnauthenticatedRequestCannotStartAGame() throws Exception {

        mvc.perform(post("/api/games/quick-trivia/attempts"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.message").value("Log in to play."));
        verifyNoInteractions(games);
    }

    @Test
    void startsAGameAndOmitsTheAnswerKeyFromTheResponse() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.start("owner", "quick-trivia", false)).thenReturn(ATTEMPT);

        mvc.perform(post("/api/games/quick-trivia/attempts").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("attempt"))
                .andExpect(jsonPath("$.nextQuestion.options[0]").value("True"))
                .andExpect(jsonPath("$.nextQuestion.type").value("TRUE_FALSE"))
                .andExpect(jsonPath("$.nextQuestion.correctOption").doesNotExist())
                .andExpect(jsonPath("$.nextQuestion.correctOptions").doesNotExist())
                .andExpect(jsonPath("$.nextQuestion.expectedValue").doesNotExist());
    }

    @Test
    void passesTheStartNewFlagToTheGameService() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.start("owner", "quick-trivia", true)).thenReturn(ATTEMPT);

        mvc.perform(post("/api/games/quick-trivia/attempts").queryParam("startNew", "true").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("attempt"));
    }

    @Test
    void loadsTheSavedAttemptForTheSignedInPlayer() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.getAttempt("owner", "attempt")).thenReturn(ATTEMPT);

        mvc.perform(get("/api/attempts/attempt").cookie(COOKIE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalScore").value(10));
    }

    @Test
    void submitsTheSelectedOptionAndReturnsStoredScores() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.answer("owner", "attempt", new AnswerSubmission("first", 1, null, null))).thenReturn(ATTEMPT);

        mvc.perform(post("/api/attempts/attempt/answers").cookie(COOKIE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"questionId":"first","selectedOption":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answers[0].points").value(10))
                .andExpect(jsonPath("$.nextQuestion.id").value("second"));
    }

    @Test
    void bindsMultipleSelectionsAndNumericAnswers() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);
        when(games.answer("owner", "attempt", new AnswerSubmission("first", null, List.of(1, 2), null)))
                .thenReturn(ATTEMPT);
        when(games.answer("owner", "attempt", new AnswerSubmission("second", null, null, "2.50")))
                .thenReturn(ATTEMPT);

        mvc.perform(post("/api/attempts/attempt/answers").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionId\":\"first\",\"selectedOptions\":[1,2]}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/attempts/attempt/answers").cookie(COOKIE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionId\":\"second\",\"value\":\"2.50\"}"))
                .andExpect(status().isOk());
    }

}
