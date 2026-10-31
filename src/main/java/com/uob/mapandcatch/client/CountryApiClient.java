package com.uob.mapandcatch.client;

import com.uob.mapandcatch.config.CountryApiProperties;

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
    public record Country(String name, String capital, String flagUrl) {}

    private static final List<Country> PRACTICE = List.of(
            practice("Germany", "Berlin"),
            practice("France", "Paris"),
            practice("Japan", "Tokyo"),
            practice("Canada", "Ottawa"),
            practice("Italy", "Rome"),
            practice("Spain", "Madrid"),
            practice("Brazil", "Brasilia"),
            practice("Australia", "Canberra"),
            practice("Egypt", "Cairo"),
            practice("Kenya", "Nairobi"),
            practice("Norway", "Oslo"),
            practice("Sweden", "Stockholm"),
            practice("Mexico", "Mexico City"),
            practice("Argentina", "Buenos Aires"),
            practice("Peru", "Lima"),
            practice("Thailand", "Bangkok"),
            practice("Vietnam", "Hanoi"),
            practice("Poland", "Warsaw"),
            practice("Greece", "Athens"),
            practice("Portugal", "Lisbon"));

    private static final int PAGE_SIZE = 100;
    private static final int[] OFFSETS = {0, 100, 200};

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final CountryApiProperties properties;

    private List<Country> cache = List.of();
    private Instant cachedAt = Instant.EPOCH;

    public boolean isPractice() {
        return properties.mode() == CountryApiProperties.Mode.PRACTICE;
    }

    public synchronized List<Country> countries() {
        if (isPractice()) {
            log.debug("Country API: practice mode, using {} built-in countries", PRACTICE.size());
            return PRACTICE;
        }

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
            log.debug("Country API: loaded and cached {} usable countries", cache.size());
            return cache;
        }
        catch (Exception e) {
            log.warn("Country API call failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Country questions are temporarily unavailable", e);
        }
    }

    private static Country practice(String name, String capital) {
        return new Country(name, capital, "https://placehold.co/600x400/png?text=" + name.replace(' ', '+'));
    }

    private JsonNode fetchPage(int offset) throws Exception {
        String uri = properties.baseUrl() + "?limit=" + PAGE_SIZE + "&offset=" + offset
                + "&response_fields=names.common,capitals,flag.url_png";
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

    private Country toCountry(JsonNode item) {
        String name = item.path("names").path("common").asText("");
        JsonNode capitals = item.path("capitals");
        String capital = capitals.isArray() && !capitals.isEmpty() ? capitals.get(0).path("name").asText("") : "";
        String flag = item.path("flag").path("url_png").asText("");

        if (name.isBlank() || capital.isBlank() || flag.isBlank() || name.equalsIgnoreCase("India")) {
            return null;
        }

        return new Country(name, capital, flag);
    }
}
