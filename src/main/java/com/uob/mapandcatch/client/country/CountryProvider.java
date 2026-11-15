package com.uob.mapandcatch.client.country;

import java.util.List;

/** Where the quiz gets its countries from. The rest of the code only knows this interface, so the source can change. */
public interface CountryProvider {
    List<Country> countries();
}
