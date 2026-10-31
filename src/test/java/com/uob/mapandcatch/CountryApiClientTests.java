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

import java.util.List;

class CountryApiClientTests {
    @Test
    void practiceModeServesPlaceholderCountriesWithoutAnApiKey() {
        CountryApiClient client = client(CountryApiProperties.Mode.LOCAL, "");

        List<CountryApiClient.Country> countries = client.countries();

        assertTrue(client.isPractice());
        assertTrue(countries.size() >= 4);
        assertTrue(countries.stream().noneMatch(country -> country.name().equals("India")));
        assertTrue(countries.stream().allMatch(country -> country.flagUrl().startsWith("https://placehold.co/")));
        assertEquals(countries.size(), countries.stream().map(CountryApiClient.Country::name).distinct().count());
    }

    @Test
    void liveModeStillNeedsTheApiKey() {
        CountryApiClient client = client(CountryApiProperties.Mode.PRODUCTION, "");

        ResponseStatusException error = assertThrows(ResponseStatusException.class, client::countries);

        assertFalse(client.isPractice());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    private CountryApiClient client(CountryApiProperties.Mode mode, String apiKey) {
        return new CountryApiClient(null, new CountryApiProperties("https://example.test", apiKey, mode, "https://placehold.co/600x400/png?text="));
    }
}
