package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.CountryApiClient.Country;
import com.uob.mapandcatch.enums.QuestionType;
import com.uob.mapandcatch.service.PreparedQuestion;
import com.uob.mapandcatch.service.WorldQuestionService;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

class WorldQuestionTests {
    private static final List<Country> WITH_DATA = List.of(
            new Country("Germany", "Berlin", "https://example.test/de.png", "Europe", "Euro"),
            new Country("Japan", "Tokyo", "https://example.test/jp.png", "Asia", "Japanese yen"),
            new Country("Kenya", "Nairobi", "https://example.test/ke.png", "Africa", "Kenyan shilling"),
            new Country("Canada", "Ottawa", "https://example.test/ca.png", "Americas", "Canadian dollar"),
            new Country("Australia", "Canberra", "https://example.test/au.png", "Oceania", "Australian dollar"));

    private final ObjectMapper json = JsonMapper.builder().build();

    @Test
    void levelThreeAsksWhichRegionACountryIsIn() {
        for (int attempt = 0; attempt < 30; attempt++) {
            PreparedQuestion question = service(WITH_DATA).prepare(3, 3);

            assertEquals(QuestionType.REGION_OF_COUNTRY, question.questionType());
            assertNull(question.imageUrl());
            assertAnswerIsRight(question, "Which region is ", " in?", Country::region);
        }
    }

    @Test
    void levelThreeAsksWhichCurrencyACountryUses() {
        for (int attempt = 0; attempt < 30; attempt++) {
            PreparedQuestion question = service(WITH_DATA).prepare(3, 4);

            assertEquals(QuestionType.CURRENCY_OF_COUNTRY, question.questionType());
            assertAnswerIsRight(question, "Which currency does ", " use?", Country::currency);
        }
    }

    @Test
    void aQuestionWithoutRegionDataFallsBackToAFlag() {
        List<Country> noData = List.of(
                new Country("Germany", "Berlin", "https://example.test/de.png"),
                new Country("Japan", "Tokyo", "https://example.test/jp.png"),
                new Country("Kenya", "Nairobi", "https://example.test/ke.png"),
                new Country("Canada", "Ottawa", "https://example.test/ca.png"));

        assertEquals(QuestionType.FLAG_TO_COUNTRY, service(noData).prepare(3, 3).questionType());
        assertEquals(QuestionType.FLAG_TO_COUNTRY, service(noData).prepare(3, 4).questionType());
    }

    @Test
    void currencyQuestionsNeedFourDifferentCurrencies() {
        List<Country> fewCurrencies = List.of(
                new Country("Germany", "Berlin", "https://example.test/de.png", "Europe", "Euro"),
                new Country("France", "Paris", "https://example.test/fr.png", "Europe", "Euro"),
                new Country("Japan", "Tokyo", "https://example.test/jp.png", "Asia", "Japanese yen"),
                new Country("Kenya", "Nairobi", "https://example.test/ke.png", "Africa", ""),
                new Country("Canada", "Ottawa", "https://example.test/ca.png", "Americas", ""));

        assertEquals(QuestionType.FLAG_TO_COUNTRY, service(fewCurrencies).prepare(3, 4).questionType());
        assertEquals(QuestionType.REGION_OF_COUNTRY, service(fewCurrencies).prepare(3, 3).questionType());
    }

    @Test
    void theFirstTwoLevelsKeepTheirQuestionTypes() {
        Set<QuestionType> levelTwo = Set.of(
                QuestionType.CAPITAL_TO_COUNTRY, QuestionType.COUNTRY_TO_CAPITAL, QuestionType.FLAG_TO_COUNTRY);

        for (int round = 1; round <= 12; round++) {
            assertEquals(QuestionType.FLAG_TO_COUNTRY, service(WITH_DATA).prepare(1, round).questionType());
            assertTrue(levelTwo.contains(service(WITH_DATA).prepare(2, round).questionType()));
        }
    }

    @Test
    void laterLevelsRotateThroughEveryType() {
        Set<QuestionType> seen = new HashSet<>();

        for (int round = 1; round <= 5; round++) {
            seen.add(service(WITH_DATA).prepare(4, round).questionType());
        }

        assertEquals(5, seen.size());
    }

    private void assertAnswerIsRight(
            PreparedQuestion question, String before, String after, Function<Country, String> field) {
        String prompt = question.prompt();
        String name = prompt.substring(before.length(), prompt.length() - after.length());
        String expected = WITH_DATA.stream()
                .filter(country -> country.name().equals(name))
                .map(field)
                .findFirst()
                .orElseThrow();
        String stored = json.readTree(question.answerJson()).path("choice").asText();

        assertEquals(expected, stored);
        assertEquals(4, question.options().size());
        assertEquals(4, Set.copyOf(question.options()).size());
        assertTrue(question.options().contains(stored));
        assertTrue(question.options().stream().allMatch(option -> WITH_DATA.stream().map(field).anyMatch(option::equals)));
    }

    private WorldQuestionService service(List<Country> countries) {
        CountryApiClient client = mock(CountryApiClient.class);
        when(client.countries()).thenReturn(countries);
        return new WorldQuestionService(client, json);
    }
}
