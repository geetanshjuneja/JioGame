package com.jiogame.controllers;

import com.jiogame.db.Player;
import com.jiogame.filters.CurrentPlayerContext;
import com.jiogame.services.interfaces.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Handles account registration, sign-in, and browser session cookies. */
@RestController
@RequestMapping("/api")
class AuthController {
    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** Reports the current account or a guest session that can upgrade during registration. */
    @GetMapping("/session")
    ResponseEntity<SessionView> session(
            @CookieValue(name = AuthService.SESSION_COOKIE, required = false) String token) {
        var player = CurrentPlayerContext.current();
        if (player != null) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SessionView(player.username(), true, player.admin()));
        }
        Player guest = auth.findLegacyPlayer(token);
        if (guest != null) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SessionView(guest.username(), false, false));
        }
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SessionView> register(@RequestBody Credentials credentials,
            @CookieValue(name = AuthService.SESSION_COOKIE, required = false) String token, HttpServletRequest request) {
        boolean alreadySignedIn = CurrentPlayerContext.current() != null;
        return signedIn(auth.register(credentials.username(), credentials.password(), token, alreadySignedIn),
                request, HttpStatus.CREATED);
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SessionView> login(@RequestBody Credentials credentials,
            @CookieValue(name = AuthService.SESSION_COOKIE, required = false) String token, HttpServletRequest request) {
        return signedIn(auth.login(credentials.username(), credentials.password(), token), request, HttpStatus.OK);
    }

    @DeleteMapping("/session")
    ResponseEntity<Void> logout(@CookieValue(name = AuthService.SESSION_COOKIE, required = false) String token,
            HttpServletRequest request) {
        auth.revoke(token);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO, request).toString()).build();
    }

    private ResponseEntity<SessionView> signedIn(AuthService.SignedIn session, HttpServletRequest request, HttpStatus status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(session.token(), AuthService.SESSION_DURATION, request).toString())
                .body(new SessionView(session.username(), true, session.admin()));
    }

    private ResponseCookie cookie(String value, Duration duration, HttpServletRequest request) {
        return ResponseCookie.from(AuthService.SESSION_COOKIE, value).httpOnly(true).sameSite("Lax")
                .secure(request.isSecure()).path("/").maxAge(duration).build();
    }

    record Credentials(String username, String password) {}
    record SessionView(String username, boolean registered, boolean admin) {}
}
