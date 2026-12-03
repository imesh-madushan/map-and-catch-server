package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.uob.mapandcatch.config.EnvironmentProperties;
import com.uob.mapandcatch.security.ClientAddress;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientAddressTests {
    @Test
    void theConnectionAddressIsUsedByDefault() {
        assertEquals("203.0.113.9", address(EnvironmentProperties.Mode.PRODUCTION, null));
        assertEquals("203.0.113.9", address(EnvironmentProperties.Mode.LOCAL, null));
    }

    @Test
    void onlyTheLocalEnvironmentHonoursTheDemoHeader() {
        assertEquals("198.51.100.7", address(EnvironmentProperties.Mode.LOCAL, "198.51.100.7"));
        assertEquals("203.0.113.9", address(EnvironmentProperties.Mode.PRODUCTION, "198.51.100.7"));
    }

    @Test
    void aDemoHeaderThatIsNotAnAddressIsIgnored() {
        assertEquals("203.0.113.9", address(EnvironmentProperties.Mode.LOCAL, "evil; drop table"));
        assertEquals("203.0.113.9", address(EnvironmentProperties.Mode.LOCAL, "../x"));
    }

    @Test
    void theForwardedHeaderIsUsedOnlyOnALoopbackConnection() {
        assertEquals("198.51.100.7", tunnel("127.0.0.1", "198.51.100.7"));
        assertEquals("2001:db8::5", tunnel("0:0:0:0:0:0:0:1", "2001:db8::5"));
        assertEquals("203.0.113.9", tunnel("203.0.113.9", "198.51.100.7"));
        assertEquals("127.0.0.1", tunnel("127.0.0.1", "evil; drop table"));
        assertEquals("198.51.100.7", tunnel("127.0.0.1", "10.0.0.1, 198.51.100.7"));
    }

    private String tunnel(String remote, String header) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        request.addHeader("X-Forwarded-For", header);

        return new ClientAddress(new EnvironmentProperties(EnvironmentProperties.Mode.PRODUCTION)).of(request);
    }

    private String address(EnvironmentProperties.Mode mode, String demoHeader) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.9");

        if (demoHeader != null) {
            request.addHeader("X-Demo-IP", demoHeader);
        }

        return new ClientAddress(new EnvironmentProperties(mode)).of(request);
    }
}
