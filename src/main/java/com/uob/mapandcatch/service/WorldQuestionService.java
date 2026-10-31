package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.CountryApiClient.Country;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.QuestionType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class WorldQuestionService {
    private static final int CHOICE_COUNT = 4;

    // The question types of each level. The round number picks the next one, round after round.
    private static final List<QuestionType> LEVEL_ONE = List.of(QuestionType.FLAG_TO_COUNTRY);
    private static final List<QuestionType> LEVEL_TWO = List.of(
            QuestionType.CAPITAL_TO_COUNTRY,
            QuestionType.COUNTRY_TO_CAPITAL,
            QuestionType.FLAG_TO_COUNTRY);
    private static final List<QuestionType> LEVEL_THREE_AND_UP = List.of(
            QuestionType.CAPITAL_TO_COUNTRY,
            QuestionType.COUNTRY_TO_CAPITAL,
            QuestionType.FLAG_TO_COUNTRY,
            QuestionType.REGION_OF_COUNTRY,
            QuestionType.CURRENCY_OF_COUNTRY);

    private final CountryApiClient countries;
    private final ObjectMapper json;

    public boolean isPractice() {
        return countries.isPractice();
    }

    public PreparedQuestion prepare(int levelNo, int roundNo) {
        List<Country> pool = new ArrayList<>(countries.countries());
        Collections.shuffle(pool);

        QuestionType type = playable(questionType(levelNo, roundNo), pool);
        Country answer = pool.stream().filter(country -> hasData(type, country)).findFirst().orElseThrow();
        String correct = answerOf(type, answer);
        String image = type == QuestionType.FLAG_TO_COUNTRY ? answer.flagUrl() : null;

        return new PreparedQuestion(
                GameType.WORLD,
                type,
                prompt(type, answer),
                image,
                choices(pool, correct, answerOf(type)),
                json.writeValueAsString(Map.of("choice", correct)));
    }

    private QuestionType questionType(int levelNo, int roundNo) {
        List<QuestionType> types = levelNo == 1 ? LEVEL_ONE : levelNo == 2 ? LEVEL_TWO : LEVEL_THREE_AND_UP;
        return types.get(roundNo % types.size());
    }

    /**
     * Region and currency questions need countries that have that data and enough different answers for
     * four choices. When the data is missing the round falls back to a flag question.
     */
    private QuestionType playable(QuestionType type, List<Country> pool) {
        Function<Country, String> answer = answerOf(type);
        long different = pool.stream().map(answer).filter(value -> !value.isBlank()).distinct().count();

        if (pool.stream().anyMatch(country -> hasData(type, country)) && different >= CHOICE_COUNT) {
            return type;
        }

        return QuestionType.FLAG_TO_COUNTRY;
    }

    private boolean hasData(QuestionType type, Country country) {
        return !answerOf(type).apply(country).isBlank();
    }

    private String answerOf(QuestionType type, Country country) {
        return answerOf(type).apply(country);
    }

    private Function<Country, String> answerOf(QuestionType type) {
        return switch (type) {
            case COUNTRY_TO_CAPITAL -> Country::capital;
            case REGION_OF_COUNTRY -> Country::region;
            case CURRENCY_OF_COUNTRY -> Country::currency;
            default -> Country::name;
        };
    }

    private List<String> choices(List<Country> pool, String correct, Function<Country, String> answer) {
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        distinct.add(correct);

        for (Country country : pool) {
            String value = answer.apply(country);

            if (!value.isBlank()) {
                distinct.add(value);
            }

            if (distinct.size() == CHOICE_COUNT) {
                break;
            }
        }

        if (distinct.size() < CHOICE_COUNT) {
            throw new IllegalStateException("Not enough distinct country answers");
        }

        List<String> options = new ArrayList<>(distinct);
        Collections.shuffle(options);
        return options;
    }

    private String prompt(QuestionType type, Country answer) {
        return switch (type) {
            case FLAG_TO_COUNTRY -> "Which country has this flag?";
            case CAPITAL_TO_COUNTRY -> "Which country has " + answer.capital() + " as its capital?";
            case COUNTRY_TO_CAPITAL -> "What is the capital of " + answer.name() + "?";
            case REGION_OF_COUNTRY -> "Which region is " + answer.name() + " in?";
            case CURRENCY_OF_COUNTRY -> "Which currency does " + answer.name() + " use?";
            default -> throw new IllegalStateException("Unsupported World question type");
        };
    }
}
