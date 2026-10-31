package com.uob.mapandcatch.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.uob.mapandcatch.client.CountryApiClient.Country;
import com.uob.mapandcatch.config.CountryApiProperties;
import com.uob.mapandcatch.config.EnvironmentProperties;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class CountryParsingTests {
    private final ObjectMapper json = JsonMapper.builder().build();
    private final CountryApiClient client = new CountryApiClient(
            json,
            new CountryApiProperties("https://example.test", "key"),
            new EnvironmentProperties(EnvironmentProperties.Mode.PRODUCTION));

    @Test
    void readsTheRegionAndTheOnlyCurrency() {
        Country country = parse("""
                {"names":{"common":"Germany"},"capitals":[{"name":"Berlin"}],
                 "flag":{"url_png":"https://example.test/de.png"},"region":"Europe",
                 "currencies":[{"code":"EUR","name":"Euro","symbol":"€"}]}""");

        assertEquals("Europe", country.region());
        assertEquals("Euro", country.currency());
    }

    @Test
    void aCountryWithSeveralCurrenciesGetsNoCurrencyQuestion() {
        Country country = parse("""
                {"names":{"common":"Bhutan"},"capitals":[{"name":"Thimphu"}],
                 "flag":{"url_png":"https://example.test/bt.png"},"region":"Asia",
                 "currencies":[{"name":"Bhutanese ngultrum"},{"name":"Indian rupee"}]}""");

        assertEquals("Asia", country.region());
        assertEquals("", country.currency());
    }

    @Test
    void missingRegionAndCurrencyStayEmptyAndTheCountryIsStillUsable() {
        Country country = parse("""
                {"names":{"common":"Kenya"},"capitals":[{"name":"Nairobi"}],
                 "flag":{"url_png":"https://example.test/ke.png"}}""");

        assertEquals("Kenya", country.name());
        assertEquals("", country.region());
        assertEquals("", country.currency());
    }

    @Test
    void aCountryWithoutACapitalIsStillSkipped() {
        assertNull(parse("""
                {"names":{"common":"Nowhere"},"flag":{"url_png":"https://example.test/x.png"},"region":"Asia"}"""));
    }

    private Country parse(String text) {
        return client.toCountry(json.readTree(text));
    }
}
