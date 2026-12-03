package com.uob.mapandcatch.security;

import com.uob.mapandcatch.config.RateLimitProperties;
import com.uob.mapandcatch.exception.ApiErrorResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits login and register requests per client address, and game and account requests per player.
 * Counts live in memory, so they reset when the server restarts.
 */
public class RateLimitFilter extends OncePerRequestFilter {
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int CLEANUP_SIZE = 10_000;

    private record Window(Instant start, int count) {}

    private final RateLimitProperties properties;
    private final ObjectMapper json;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(RateLimitProperties properties, ObjectMapper json) {
        this.properties = properties;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String group = groupOf(request);

        if (!properties.enabled() || group == null) {
            chain.doFilter(request, response);
            return;
        }

        int limit = switch (group) {
            case "auth" -> properties.authPerMinute();
            case "account" -> properties.accountPerMinute();
            default -> properties.gamePerMinute();
        };
        long retryAfter = secondsToWait(group + ":" + clientOf(group, request), limit);

        if (retryAfter > 0) {
            reject(request, response, retryAfter);
            return;
        }

        chain.doFilter(request, response);
    }

    private String groupOf(HttpServletRequest request) {
        String path = request.getRequestURI();

        if ("POST".equals(request.getMethod()) && (path.equals("/auth/login") || path.equals("/auth/register"))) {
            return "auth";
        }

        // Signing out sessions and changing the password check the password, so guessing it is slowed down.
        if (path.equals("/me/password") || path.startsWith("/me/sessions") && !"GET".equals(request.getMethod())) {
            return "account";
        }

        if (path.startsWith("/game/") || path.startsWith("/levels")) {
            return "game";
        }

        return null;
    }

    private String clientOf(String group, HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (!group.equals("auth") && authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return authentication.getName();
        }

        return ClientAddress.connectionOf(request);
    }

    /** Returns 0 when the request is allowed, otherwise the seconds until the window ends. */
    private long secondsToWait(String key, int limit) {
        Instant now = Instant.now();
        long[] wait = {0};

        windows.compute(key, (name, old) -> {
            Window current = old == null || !now.isBefore(old.start().plus(WINDOW)) ? new Window(now, 0) : old;

            if (current.count() >= limit) {
                long millis = Duration.between(now, current.start().plus(WINDOW)).toMillis();
                wait[0] = Math.max(1, (long) Math.ceil(millis / 1000.0));
                return current;
            }

            return new Window(current.start(), current.count() + 1);
        });

        if (windows.size() > CLEANUP_SIZE) {
            windows.values().removeIf(window -> !now.isBefore(window.start().plus(WINDOW)));
        }

        return wait[0];
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, long retryAfter) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(retryAfter));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(), 429, "RATE_LIMITED", "Too many requests, try again in " + retryAfter + " seconds", request.getRequestURI());
        response.getWriter().write(json.writeValueAsString(body));
    }
}
