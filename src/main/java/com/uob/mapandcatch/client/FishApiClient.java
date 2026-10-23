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

@Component
public class FishApiClient {

    public record FishQuestion(String imageUrl, int fish, int chest) {}

    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final ObjectMapper json;

    private final String url;

    public FishApiClient(ObjectMapper json, @Value("${mapandcatch.fish.base-url}") String url) {
        this.json = json;
        this.url = url;
    }

    public FishQuestion fetch() {
        try {
            HttpRequest request =
                    HttpRequest.newBuilder(URI.create(url + "?out=json&base64=no"))
                            .timeout(Duration.ofSeconds(10))
                            .GET()
                            .build();
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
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
            return new FishQuestion(image, fish, chest);
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Fish bonus is temporarily unavailable", e);
        }
    }
}
