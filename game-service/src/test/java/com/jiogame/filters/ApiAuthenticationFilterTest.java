package com.jiogame.filters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.jiogame.db.Player;
import com.jiogame.services.interfaces.AuthService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class ApiAuthenticationFilterTest {
    private final AuthService auth = mock(AuthService.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final ApiAuthenticationFilter filter = new ApiAuthenticationFilter(auth, json);

    @Test
    void exposesOnlyPublicIdentityWhileTheHandlerRunsAndClearsItAfterward() throws Exception {
        var request = signedInRequest();
        var observed = new AtomicReference<CurrentPlayerContext.CurrentPlayer>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (incoming, outgoing) -> observed.set(CurrentPlayerContext.current()));

        assertThat(observed.get()).isEqualTo(new CurrentPlayerContext.CurrentPlayer("player", "GamePlayer", false));
        assertThat(CurrentPlayerContext.current()).isNull();
        verify(auth).findSignedInPlayer("session");
    }

    @Test
    void clearsContextAfterAHandlerThrowsSoTheNextRequestOnThatThreadIsAnonymous() throws Exception {
        assertThatThrownBy(() -> filter.doFilter(signedInRequest(), new MockHttpServletResponse(), (incoming, outgoing) -> {
            assertThat(CurrentPlayerContext.requirePlayerId()).isEqualTo("player");
            throw new ServletException("handler failed");
        })).isInstanceOf(ServletException.class).hasMessage("handler failed");

        assertThat(CurrentPlayerContext.current()).isNull();
        var anonymous = new MockHttpServletRequest("GET", "/api/session");
        filter.doFilter(anonymous, new MockHttpServletResponse(),
                (incoming, outgoing) -> assertThat(CurrentPlayerContext.current()).isNull());
        assertThat(CurrentPlayerContext.current()).isNull();
    }

    @Test
    void rejectsAnInvalidSessionWithoutCallingTheHandler() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/games");
        request.setCookies(new Cookie(AuthService.SESSION_COOKIE, "invalid"));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNull();
        assertThat(CurrentPlayerContext.current()).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(json.readTree(response.getContentAsString()).get("message").asString()).isEqualTo("Log in to play.");
    }

    @ParameterizedTest
    @CsvSource({"POST, /api/login", "POST, /api/register", "GET, /api/session",
            "HEAD, /api/session", "DELETE, /api/session"})
    void permitsThePublicAuthenticationRoutesUnderAContextPath(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, "/app" + path);
        request.setContextPath("/app");
        var chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(CurrentPlayerContext.current()).isNull();
        verifyNoInteractions(auth);
    }

    @ParameterizedTest
    @CsvSource({"GET, /api/games", "GET, /api/login", "POST, /api/session", "POST, /api/register/extra"})
    void requiresASessionForOtherMethodsAndPaths(String method, String path) throws Exception {
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest(method, path), response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
        verifyNoInteractions(auth);
    }

    private MockHttpServletRequest signedInRequest() {
        var request = new MockHttpServletRequest("GET", "/api/games");
        request.setCookies(new Cookie(AuthService.SESSION_COOKIE, "session"));
        when(auth.findSignedInPlayer("session"))
                .thenReturn(new Player("player", "GamePlayer", Instant.EPOCH, "gameplayer", "hash"));
        return request;
    }

}
