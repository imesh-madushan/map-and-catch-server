package com.uob.mapandcatch.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class CurrentPlayer {
    /** The id of the session the request was made from. */
    public String sessionId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwt) || jwt.getToken().getId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        return jwt.getToken().getId();
    }

    public long id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwt) || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }

        try {
            return Long.parseLong(jwt.getToken().getSubject());
        }
        catch (NumberFormatException | NullPointerException error) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid player identity");
        }
    }
}
