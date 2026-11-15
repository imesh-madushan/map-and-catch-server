package com.uob.mapandcatch.client.geo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import com.uob.mapandcatch.config.GeoIpProperties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Runs the client against a tiny local server that answers like the real IP location service. */
class GeoIpLookupClientTests {
    private static final String ANSWER = """
            {"ip":"31.13.71.36","isp":"Facebook, Inc.","latitude":40.7128,"longitude":-74.006,"postal_code":"",
             "city":"New York","country_code":"US","country_name":"United States","continent_name":"North America",
             "region":"New York","success":true,"premium":false}""";

    private HttpServer server;
    private final List<String> paths = Collections.synchronizedList(new ArrayList<>());
    private volatile int status = 200;
    private volatile String body = ANSWER;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            paths.add(exchange.getRequestURI().getPath());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void readsTheCountryCityAndPosition() {
        Location location = client().locate("31.13.71.36");

        assertEquals("US", location.countryCode());
        assertEquals("United States", location.country());
        assertEquals("New York", location.city());
        assertEquals(40.7128, location.latitude());
        assertEquals(-74.006, location.longitude());
        assertEquals("New York, United States", location.label());
        assertEquals(List.of("/31.13.71.36"), paths);
    }

    @Test
    void anUnsuccessfulAnswerIsAnUnknownLocation() {
        body = "{\"success\":false}";

        assertEquals(Location.UNKNOWN, client().locate("31.13.71.36"));
        assertEquals("Unknown location", Location.UNKNOWN.label());
    }

    @Test
    void aServerErrorIsAnUnknownLocation() {
        status = 500;

        assertEquals(Location.UNKNOWN, client().locate("31.13.71.36"));
    }

    @Test
    void aServiceThatIsDownIsAnUnknownLocation() {
        GeoIpLookupClient client = client();
        server.stop(0);

        assertEquals(Location.UNKNOWN, client.locate("31.13.71.36"));
    }

    @Test
    void anAnswerIsKeptSoTheServiceIsAskedOnlyOnce() {
        GeoIpLookupClient client = client();

        client.locate("31.13.71.36");
        client.locate("31.13.71.36");

        assertEquals(1, paths.size());
    }

    @Test
    void localAddressesAreNeverSentOut() {
        GeoIpLookupClient client = client();

        for (String ip : List.of("127.0.0.1", "10.1.2.3", "192.168.1.20", "172.16.5.5", "169.254.1.1", "::1", "fd00::1")) {
            assertEquals(Location.LOCAL, client.locate(ip), ip);
        }

        assertTrue(paths.isEmpty());
        assertEquals("Local network", Location.LOCAL.label());
    }

    @Test
    void textThatIsNotAnAddressIsNeverSentOut() {
        GeoIpLookupClient client = client();

        for (String text : new String[] {null, "", "abc", "1.2.3", "300.1.1.1", "1.2.3.4/../x", "1.2.3.4?x=y", "example.com"}) {
            assertEquals(Location.UNKNOWN, client.locate(text), String.valueOf(text));
        }

        assertTrue(paths.isEmpty());
    }

    @Test
    void recognisesPlainAddresses() {
        assertTrue(GeoIpLookupClient.isAddress("8.8.8.8"));
        assertTrue(GeoIpLookupClient.isAddress("2001:4860:4860::8888"));
        assertFalse(GeoIpLookupClient.isAddress("8.8.8"));
        assertFalse(GeoIpLookupClient.isAddress("not an address"));
    }

    private GeoIpLookupClient client() {
        return new GeoIpLookupClient(
                JsonMapper.builder().build(), new GeoIpProperties("http://127.0.0.1:" + server.getAddress().getPort()));
    }
}
