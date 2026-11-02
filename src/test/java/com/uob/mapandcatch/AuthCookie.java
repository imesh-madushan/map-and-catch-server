package com.uob.mapandcatch;

import com.uob.mapandcatch.security.SessionCookie;

import org.springframework.mock.web.MockHttpServletResponse;

import java.net.http.HttpResponse;
import java.util.List;

/** Reads the login token out of the Set-Cookie header, because it is never part of a response body. */
final class AuthCookie {
    private AuthCookie() {}

    static String token(MockHttpServletResponse response) {
        return token(response.getHeaders("Set-Cookie"));
    }

    static String token(HttpResponse<?> response) {
        return token(response.headers().allValues("Set-Cookie"));
    }

    private static String token(List<String> setCookies) {
        for (String header : setCookies) {
            if (header.startsWith(SessionCookie.NAME + "=")) {
                String value = header.substring(SessionCookie.NAME.length() + 1);
                int end = value.indexOf(';');
                return end < 0 ? value : value.substring(0, end);
            }
        }

        throw new AssertionError("no " + SessionCookie.NAME + " cookie in " + setCookies);
    }
}
