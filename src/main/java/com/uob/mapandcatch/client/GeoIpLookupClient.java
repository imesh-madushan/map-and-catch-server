package com.uob.mapandcatch.client;

import com.uob.mapandcatch.config.GeoIpProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Looks an address up with the geoiplookup.io style service: GET {base}/{ip} answers JSON with country_name,
 * city and so on. Addresses on the local machine or network are never sent out, answers are kept for a day,
 * and any failure gives an unknown location, so a slow or broken service can never stop a sign in.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeoIpLookupClient implements GeoLocator {
    private static final Duration KEEP_FOR = Duration.ofDays(1);
    private static final int MAX_KEPT = 1000;
    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");

    private record Kept(Location location, Instant at) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final Map<String, Kept> cache = new ConcurrentHashMap<>();
    private final ObjectMapper json;
    private final GeoIpProperties properties;

    @Override
    public Location locate(String ip) {
        if (!isAddress(ip)) {
            return Location.UNKNOWN;
        }

        if (isPrivate(ip)) {
            return Location.LOCAL;
        }

        Kept kept = cache.get(ip);

        if (kept != null && kept.at().isAfter(Instant.now().minus(KEEP_FOR))) {
            return kept.location();
        }

        Location found = fetch(ip);

        if (found != Location.UNKNOWN) {
            if (cache.size() >= MAX_KEPT) {
                cache.clear();
            }

            cache.put(ip, new Kept(found, Instant.now()));
        }

        return found;
    }

    private Location fetch(String ip) {
        try {
            String base = properties.baseUrl().replaceAll("/+$", "");
            HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/" + ip))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            long started = System.nanoTime();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            log.debug("Geo API: {} answered {} in {} ms", ip, response.statusCode(), (System.nanoTime() - started) / 1_000_000);

            if (response.statusCode() != 200) {
                return Location.UNKNOWN;
            }

            JsonNode data = json.readTree(response.body());

            if (!data.path("success").asBoolean(false)) {
                return Location.UNKNOWN;
            }

            return new Location(
                    data.path("country_code").asText(""),
                    data.path("country_name").asText(""),
                    data.path("city").asText(""),
                    data.path("region").asText(""),
                    number(data.path("latitude")),
                    number(data.path("longitude")));
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Location.UNKNOWN;
        }
        catch (Exception e) {
            log.warn("Geo API call failed: {}", e.getMessage());
            return Location.UNKNOWN;
        }
    }

    private static Double number(JsonNode value) {
        return value.isNumber() ? value.asDouble() : null;
    }

    /** Only a plain IPv4 or IPv6 literal, so nothing else can ever be put into the request address. */
    static boolean isAddress(String value) {
        if (value == null) {
            return false;
        }

        var v4 = IPV4.matcher(value);

        if (v4.matches()) {
            for (int part = 1; part <= 4; part++) {
                if (Integer.parseInt(v4.group(part)) > 255) {
                    return false;
                }
            }

            return true;
        }

        return value.contains(":") && IPV6.matcher(value).matches();
    }

    static boolean isPrivate(String ip) {
        try {
            InetAddress address = InetAddress.getByName(ip);
            byte[] bytes = address.getAddress();
            boolean uniqueLocalV6 = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;

            return address.isLoopbackAddress()
                    || address.isAnyLocalAddress()
                    || address.isSiteLocalAddress()
                    || address.isLinkLocalAddress()
                    || uniqueLocalV6;
        }
        catch (Exception e) {
            return true;
        }
    }
}
