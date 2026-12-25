package com.jiogame.controllers;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jiogame.db.Player;
import com.jiogame.filters.ApiAuthenticationFilter;
import com.jiogame.services.interfaces.AuthService;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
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
class AuthControllerTest {
    private static final String CREDENTIALS = """
            {"username":"GamePlayer","password":"a-test-password"}
            """;
    private static final Player PLAYER = new Player("player", "GamePlayer", Instant.EPOCH, "gameplayer", "hash");

    @Mock AuthService auth;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth))
                .setControllerAdvice(new ApiErrors())
                .addFilter(new ApiAuthenticationFilter(auth, JsonMapper.builder().build()), "/api/*").build();
    }

    @Test
    void signedInSessionReturnsOnlyPublicFields() throws Exception {
        when(auth.findSignedInPlayer("session")).thenReturn(PLAYER);

        mvc.perform(get("/api/session").cookie(cookie("session")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.username").value("GamePlayer"))
                .andExpect(jsonPath("$.registered").value(true))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.id").doesNotExist());
    }

    @Test
    void legacySessionIsPresentedAsUnregistered() throws Exception {
        when(auth.findLegacyPlayer("legacy")).thenReturn(new Player("legacy", "Guest", Instant.EPOCH, null, null));

        mvc.perform(get("/api/session").cookie(cookie("legacy")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Guest"))
                .andExpect(jsonPath("$.registered").value(false));
    }

    @Test
    void anonymousSessionReturnsUnauthorized() throws Exception {
        mvc.perform(get("/api/session"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void registerSetsAPersistentSessionCookieAndPassesAlongTheLegacyCookie() throws Exception {
        when(auth.register("GamePlayer", "a-test-password", "legacy", false))
                .thenReturn(new AuthService.SignedIn("GamePlayer", "new-session", false));

        mvc.perform(post("/api/register").contentType(MediaType.APPLICATION_JSON).content(CREDENTIALS)
                        .cookie(cookie("legacy")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("jiogame_session=new-session"), containsString("Path=/"),
                        containsString("Max-Age=2592000"), containsString("HttpOnly"),
                        containsString("SameSite=Lax"), not(containsString("Secure")))))
                .andExpect(jsonPath("$.registered").value(true))
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void loginOverHttpsMarksTheSessionCookieSecure() throws Exception {
        when(auth.login("GamePlayer", "a-test-password", null))
                .thenReturn(new AuthService.SignedIn("GamePlayer", "new-session", true));

        mvc.perform(post("/api/login").secure(true).contentType(MediaType.APPLICATION_JSON).content(CREDENTIALS))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")))
                .andExpect(jsonPath("$.username").value("GamePlayer"))
                .andExpect(jsonPath("$.admin").value(true));
    }

    @Test
    void logoutRevokesTheServerSessionAndClearsTheBrowserCookie() throws Exception {
        mvc.perform(delete("/api/session").cookie(cookie("session")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                        containsString("jiogame_session="), containsString("Max-Age=0"))));
        verify(auth).revoke("session");
    }

    private static Cookie cookie(String token) {
        return new Cookie(AuthService.SESSION_COOKIE, token);
    }
}
