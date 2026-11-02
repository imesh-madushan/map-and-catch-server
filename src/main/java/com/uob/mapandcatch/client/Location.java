package com.uob.mapandcatch.client;

/** Where an IP address is, as far as the location service knows. Empty parts mean it did not say. */
public record Location(
        String countryCode, String country, String city, String region, Double latitude, Double longitude) {
    public static final Location UNKNOWN = new Location("", "", "", "", null, null);
    public static final Location LOCAL = new Location("", "Local network", "", "", null, null);

    public String label() {
        if (country.isBlank()) {
            return "Unknown location";
        }

        return city.isBlank() ? country : city + ", " + country;
    }
}
