package com.uob.mapandcatch.client;

import java.util.List;

/** Where the quiz gets its countries from. The rest of the code only knows this interface, so the source can change. */
public interface CountryProvider {
    /** The region and currency are empty when the country has no clear value for them. */
    record Country(String name, String capital, String flagUrl, String region, String currency) {
        public Country(String name, String capital, String flagUrl) {
            this(name, capital, flagUrl, "", "");
        }
    }

    List<Country> countries();

    /** True in the local environment, where games are kept apart from the real ones. */
    boolean isPractice();
}
