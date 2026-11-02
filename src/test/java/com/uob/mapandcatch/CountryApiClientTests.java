package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.config.CountryApiProperties;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class CountryApiClientTests {
    @Test
    void theApiKeyIsRequired() {
        {
            CountryApiClient client = client("");

            ResponseStatusException error = assertThrows(ResponseStatusException.class, client::countries);

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        }
    }

    private CountryApiClient client(String apiKey) {
        return new CountryApiClient(null, new CountryApiProperties("https://example.test", apiKey));
    }
}
