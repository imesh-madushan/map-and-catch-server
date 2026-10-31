package com.uob.mapandcatch.client;

import com.uob.mapandcatch.config.CountryApiProperties;
import com.uob.mapandcatch.config.EnvironmentProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class CountryApiClient {
    /** The region and currency are empty when the country has no clear value for them. */
    public record Country(String name, String capital, String flagUrl, String region, String currency) {
        public Country(String name, String capital, String flagUrl) {
            this(name, capital, flagUrl, "", "");
        }
    }

    private static final int PAGE_SIZE = 100;
    private static final int[] OFFSETS = {0, 100, 200};

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final CountryApiProperties properties;
    private final EnvironmentProperties environment;

    private List<Country> cache = List.of();
    private Instant cachedAt = Instant.EPOCH;

    public boolean isPractice() {
        return environment.isLocal();
    }

    public synchronized List<Country> countries() {
        if (!cache.isEmpty() && cachedAt.isAfter(Instant.now().minus(Duration.ofDays(1)))) {
            log.debug("Country API: using {} cached countries", cache.size());
            return cache;
        }

        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Country API key is not configured");
        }

        try {
            List<Country> countries = new ArrayList<>();

            for (int offset : OFFSETS) {
                JsonNode objects = fetchPage(offset);

                for (JsonNode item : objects) {
                    Country country = toCountry(item);

                    if (country != null) {
                        countries.add(country);
                    }
                }

                if (objects.size() < PAGE_SIZE) {
                    break;
                }
            }

            if (countries.size() < 4) {
                throw new IllegalStateException("Too few usable countries");
            }

            cache = List.copyOf(countries);
            cachedAt = Instant.now();
            log.debug("Country API: loaded and cached {} usable countries, for example {} with flag {}", cache.size(), cache.get(0).name(), cache.get(0).flagUrl());
            return cache;
        }
        catch (Exception e) {
            log.warn("Country API call failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Country questions are temporarily unavailable", e);
        }
    }

    private JsonNode fetchPage(int offset) throws Exception {
        String uri = properties.baseUrl() + "?limit=" + PAGE_SIZE + "&offset=" + offset
                + "&response_fields=names.common,capitals,flag.url_png,region,currencies";
        HttpRequest request = HttpRequest.newBuilder(URI.create(uri))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + properties.apiKey())
                .GET()
                .build();
        long started = System.nanoTime();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        log.debug("Country API: offset {} answered {} in {} ms", offset, response.statusCode(), (System.nanoTime() - started) / 1_000_000);

        if (response.statusCode() != 200) {
            throw new IllegalStateException("Country API returned " + response.statusCode());
        }

        JsonNode objects = json.readTree(response.body()).path("data").path("objects");

        if (!objects.isArray()) {
            throw new IllegalStateException("Invalid country API response");
        }

        return objects;
    }

    Country toCountry(JsonNode item) {
        String name = item.path("names").path("common").asText("");
        JsonNode capitals = item.path("capitals");
        String capital = capitals.isArray() && !capitals.isEmpty() ? capitals.get(0).path("name").asText("") : "";
        String flag = item.path("flag").path("url_png").asText("");

        if (name.isBlank() || capital.isBlank() || flag.isBlank() || name.equalsIgnoreCase("India")) {
            return null;
        }

        String region = item.path("region").asText("");
        JsonNode currencies = item.path("currencies");
        // Only a country with exactly one currency gets currency questions, so the answer is clear.
        String currency = currencies.isArray() && currencies.size() == 1 ? currencies.get(0).path("name").asText("") : "";

        return new Country(name, capital, flag, region, currency);
    }
}
