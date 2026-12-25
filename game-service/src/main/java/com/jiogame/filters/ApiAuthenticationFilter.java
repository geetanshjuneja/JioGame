package com.jiogame.filters;

import com.jiogame.controllers.ApiPaths;
import com.jiogame.db.Player;
import com.jiogame.dto.ApiError;
import com.jiogame.services.interfaces.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;
import tools.jackson.databind.ObjectMapper;

/** Resolves the session cookie and scopes the signed-in player to the API request thread. */
public final class ApiAuthenticationFilter extends OncePerRequestFilter {
    private final AuthService auth;
    private final ObjectMapper json;

    public ApiAuthenticationFilter(AuthService auth, ObjectMapper json) {
        this.auth = auth;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            var cookie = WebUtils.getCookie(request, AuthService.SESSION_COOKIE);
            Player player = cookie == null ? null : auth.findSignedInPlayer(cookie.getValue());
            if (player != null) {
                CurrentPlayerContext.set(player.id(), player.username(), player.isAdmin());
            } else if (!allowsAnonymous(request)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                json.writeValue(response.getOutputStream(),
                        new ApiError(CurrentPlayerContext.LOGIN_REQUIRED_MESSAGE));
                return;
            }

            chain.doFilter(request, response);
        } finally {
            CurrentPlayerContext.clear();
        }
    }

    /** Allows only the methods used for sign-in, registration, and session management. */
    private boolean allowsAnonymous(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();
        return switch (path) {
            case ApiPaths.LOGIN, ApiPaths.REGISTER -> HttpMethod.POST.matches(method);
            case ApiPaths.SESSION -> HttpMethod.GET.matches(method) || HttpMethod.HEAD.matches(method)
                    || HttpMethod.DELETE.matches(method);
            default -> false;
        };
    }
}
