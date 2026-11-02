package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.uob.mapandcatch.service.DeviceLabel;

import org.junit.jupiter.api.Test;

class DeviceLabelTests {
    @Test
    void namesTheBrowserAndTheSystem() {
        assertEquals("Chrome on Windows", DeviceLabel.of(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"));
        assertEquals("Edge on Windows", DeviceLabel.of(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0"));
        assertEquals("Firefox on Linux", DeviceLabel.of("Mozilla/5.0 (X11; Linux x86_64; rv:121.0) Gecko/20100101 Firefox/121.0"));
    }

    @Test
    void phonesAreNotMistakenForLinuxOrMac() {
        assertEquals("Safari on iOS", DeviceLabel.of(
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"));
        assertEquals("Chrome on Android", DeviceLabel.of(
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"));
    }

    @Test
    void unknownOrMissingTextGivesAFriendlyName() {
        assertEquals("Unknown device", DeviceLabel.of(null));
        assertEquals("Unknown device", DeviceLabel.of("  "));
        assertEquals("Unknown device", DeviceLabel.of("PostmanRuntime/7.36.0"));
    }
}
