package com.uob.mapandcatch.security;

import com.uob.mapandcatch.config.EnvironmentProperties;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * The address a request came from. It is the direct connection address, as in the rate limit. Only in the local
 * environment an X-Demo-IP header can stand in for it, so a developer on one machine can show a sign in from abroad.
 */
@Component
@RequiredArgsConstructor
public class ClientAddress {
    private static final Pattern LITERAL = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    private final EnvironmentProperties environment;

    public String of(HttpServletRequest request) {
        String demo = request.getHeader("X-Demo-IP");

        if (environment.isLocal() && demo != null && LITERAL.matcher(demo.trim()).matches()) {
            return demo.trim();
        }

        return request.getRemoteAddr();
    }
}
