package com.uob.mapandcatch.client;

import com.uob.mapandcatch.config.FishApiProperties;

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

@Slf4j
@Component
@RequiredArgsConstructor
public class FishApiClient {
    public record FishQuestion(String imageUrl, int fish, int chest) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final FishApiProperties properties;

    public FishQuestion fetch() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(properties.baseUrl() + "?out=json&base64=no"))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            long started = System.nanoTime();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            log.debug("Fish API: answered {} in {} ms", response.statusCode(), (System.nanoTime() - started) / 1_000_000);

            if (response.statusCode() != 200) {
                throw new IllegalStateException("Fish API returned " + response.statusCode());
            }

            JsonNode data = json.readTree(response.body());
            String image = data.path("question").asText("");

            if (!image.startsWith("https://") && !image.startsWith("http://")) {
                throw new IllegalStateException("Fish API did not return an image URL");
            }

            int fish = data.path("fish").asInt(-1);
            int chest = data.path("chest").asInt(-1);

            if (fish < 0 || chest < 0) {
                throw new IllegalStateException("Fish API did not return counts");
            }

            log.debug("Fish API: received a bonus image {}", image);
            return new FishQuestion(image, fish, chest);
        }
        catch (Exception e) {
            log.warn("Fish API call failed: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Fish bonus is temporarily unavailable", e);
        }
    }
}
