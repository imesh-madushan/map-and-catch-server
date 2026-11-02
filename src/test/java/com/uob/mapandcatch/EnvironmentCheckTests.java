package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.uob.mapandcatch.config.CookieProperties;
import com.uob.mapandcatch.config.CorsProperties;
import com.uob.mapandcatch.config.CountryApiProperties;
import com.uob.mapandcatch.config.EnvironmentCheck;
import com.uob.mapandcatch.config.EnvironmentProperties;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

class EnvironmentCheckTests {
    @Test
    void localModeAcceptsOnlyLocalhostOrigins() {
        assertDoesNotThrow(() -> check("local", "key", "http://localhost:5173", "http://127.0.0.1:5174"));

        IllegalStateException error = assertThrows(
                IllegalStateException.class, () -> check("local", "key", "http://localhost:5173", "https://game.example.com"));
        assertTrue(error.getMessage().contains("https://game.example.com"));
    }

    @Test
    void productionAcceptsAnyOrigin() {
        assertDoesNotThrow(() -> check("production", "key", "https://game.example.com"));
    }

    @Test
    void bothEnvironmentsNeedTheCountryKey() {
        assertThrows(IllegalStateException.class, () -> check("production", "", "https://game.example.com"));
        assertThrows(IllegalStateException.class, () -> check("local", "", "http://localhost:5173"));
    }

    @Test
    void aSameSiteNoneCookieMustAlsoBeSecure() {
        assertThrows(IllegalStateException.class, () -> check("production", "key", new CookieProperties(false, "None"), "https://game.example.com"));
        assertDoesNotThrow(() -> check("production", "key", new CookieProperties(true, "None"), "https://game.example.com"));
        assertDoesNotThrow(() -> check("local", "key", new CookieProperties(false, "Lax"), "http://localhost:5173"));
    }

    private void check(String mode, String key, String... origins) {
        check(mode, key, new CookieProperties(false, "Lax"), origins);
    }

    private void check(String mode, String key, CookieProperties cookie, String... origins) {
        EnvironmentCheck check = new EnvironmentCheck(
                new EnvironmentProperties(EnvironmentProperties.Mode.valueOf(mode.toUpperCase())),
                new CountryApiProperties("https://example.test", key),
                new CorsProperties(List.of(origins)),
                cookie);
        ReflectionTestUtils.invokeMethod(check, "check");
    }
}
