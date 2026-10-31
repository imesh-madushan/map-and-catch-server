package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.config.CountryApiProperties;
import com.uob.mapandcatch.config.EnvironmentProperties;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class CountryApiClientTests {
    @Test
    void bothEnvironmentsNeedTheApiKey() {
        for (EnvironmentProperties.Mode mode : EnvironmentProperties.Mode.values()) {
            CountryApiClient client = client(mode, "");

            ResponseStatusException error = assertThrows(ResponseStatusException.class, client::countries);

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        }
    }

    @Test
    void theLocalEnvironmentMarksAttemptsAsPractice() {
        assertTrue(client(EnvironmentProperties.Mode.LOCAL, "key").isPractice());
        assertFalse(client(EnvironmentProperties.Mode.PRODUCTION, "key").isPractice());
    }

    private CountryApiClient client(EnvironmentProperties.Mode mode, String apiKey) {
        return new CountryApiClient(
                null, new CountryApiProperties("https://example.test", apiKey), new EnvironmentProperties(mode));
    }
}
