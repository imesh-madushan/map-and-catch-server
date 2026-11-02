package com.uob.mapandcatch.service;

/** A short readable name for a browser, such as "Chrome on Windows", taken from its User-Agent text. */
public final class DeviceLabel {
    private static final int MAX_LENGTH = 100;

    private DeviceLabel() {}

    public static String of(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "Unknown device";
        }

        String browser = browser(userAgent);
        String system = system(userAgent);
        String label;

        if (browser == null && system == null) {
            label = "Unknown device";
        }
        else if (browser == null) {
            label = system;
        }
        else if (system == null) {
            label = browser;
        }
        else {
            label = browser + " on " + system;
        }

        return label.length() > MAX_LENGTH ? label.substring(0, MAX_LENGTH) : label;
    }

    private static String browser(String agent) {
        if (agent.contains("Edg/")) {
            return "Edge";
        }

        if (agent.contains("OPR/")) {
            return "Opera";
        }

        if (agent.contains("Firefox/")) {
            return "Firefox";
        }

        if (agent.contains("Chrome/")) {
            return "Chrome";
        }

        return agent.contains("Safari/") ? "Safari" : null;
    }

    // Phones are checked first, because their text also contains Linux or Mac OS X.
    private static String system(String agent) {
        if (agent.contains("iPhone") || agent.contains("iPad")) {
            return "iOS";
        }

        if (agent.contains("Android")) {
            return "Android";
        }

        if (agent.contains("Windows")) {
            return "Windows";
        }

        if (agent.contains("Mac OS X") || agent.contains("Macintosh")) {
            return "macOS";
        }

        return agent.contains("Linux") || agent.contains("X11") ? "Linux" : null;
    }
}
