package com.uob.mapandcatch.client.country;

/**
 * A country as the quiz needs it, in my own words. The countries API's JSON is turned into this once, so none of
 * its field names reach the game. The region and currency are empty when the country has no clear value for them.
 */
public record Country(String name, String capital, String flagUrl, String region, String currency) {
    public Country(String name, String capital, String flagUrl) {
        this(name, capital, flagUrl, "", "");
    }
}
