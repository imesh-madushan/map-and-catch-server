package com.uob.mapandcatch.security;

import com.uob.mapandcatch.config.EnvironmentProperties;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * The address a request came from. It is the direct connection address, as in the rate limit, except behind a
 * reverse proxy or tunnel on the same machine: it connects from loopback, so the visitor's address is taken from the
 * last entry of its X-Forwarded-For header, the one the proxy added itself. The header is trusted only on a loopback
 * connection, so nobody reaching the server directly can fake an address with it. Only in the local environment an
 * X-Demo-IP header can stand in for the address, so a developer on one machine can show a sign in from abroad.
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

        return connectionOf(request);
    }

    /** The connecting client: the direct address, or the visitor's address when a local proxy forwarded the request. */
    public static String connectionOf(HttpServletRequest request) {
        String direct = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");

        if (!isLoopback(direct) || forwarded == null) {
            return direct;
        }

        // Earlier entries can come from the visitor, so only the last one is used.
        String[] entries = forwarded.split(",");
        String last = entries[entries.length - 1].trim();

        return LITERAL.matcher(last).matches() ? last : direct;
    }

    private static boolean isLoopback(String address) {
        return address != null
                && (address.startsWith("127.") || address.equals("::1") || address.equals("0:0:0:0:0:0:0:1"));
    }
}
