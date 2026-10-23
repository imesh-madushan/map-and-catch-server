package com.uob.mapandcatch.client;

import org.springframework.beans.factory.annotation.Value;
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

@Component
public class CountryApiClient {

    public record Country(String name, String capital, String flagUrl) {}

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final ObjectMapper json;

    private final String baseUrl;

    private final String apiKey;

    private List<Country> cache = List.of();

    private Instant cachedAt = Instant.EPOCH;

    public CountryApiClient(
            ObjectMapper json,
            @Value("${mapandcatch.countries.base-url}") String baseUrl,
            @Value("${mapandcatch.countries.api-key:}") String apiKey) {
        this.json = json;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
    }

    public synchronized List<Country> countries() {
        if (!cache.isEmpty() && cachedAt.isAfter(Instant.now().minus(Duration.ofDays(1)))) {
            return cache;
        }
        if (apiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Country API key is not configured");
        }
        try {
            List<Country> countries = new ArrayList<>();
            for (int offset : new int[] {0, 100, 200}) {
                String uri =
                        baseUrl
                                + "?limit=100&offset="
                                + offset
                                + "&response_fields=names.common,capitals,flag.url_png";
                HttpRequest request =
                        HttpRequest.newBuilder(URI.create(uri))
                                .timeout(Duration.ofSeconds(10))
                                .header("Authorization", "Bearer " + apiKey)
                                .GET()
                                .build();
                HttpResponse<String> response =
                        http.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    throw new IllegalStateException(
                            "Country API returned " + response.statusCode());
                }
                JsonNode objects = json.readTree(response.body()).path("data").path("objects");
                if (!objects.isArray()) {
                    throw new IllegalStateException("Invalid country API response");
                }
                for (JsonNode item : objects) {
                    String name = item.path("names").path("common").asText("");
                    JsonNode capitals = item.path("capitals");
                    String capital =
                            capitals.isArray() && !capitals.isEmpty()
                                    ? capitals.get(0).path("name").asText("")
                                    : "";
                    String flag = item.path("flag").path("url_png").asText("");
                    if (!name.isBlank()
                            && !capital.isBlank()
                            && !flag.isBlank()
                            && !name.equalsIgnoreCase("India")) {
                        countries.add(new Country(name, capital, flag));
                    }
                }
                if (objects.size() < 100) {
                    break;
                }
            }
            if (countries.size() < 4) {
                throw new IllegalStateException("Too few usable countries");
            }
            cache = List.copyOf(countries);
            cachedAt = Instant.now();
            return cache;
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Country questions are temporarily unavailable",
                    e);
        }
    }
}
