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

@Service
@RequiredArgsConstructor
public class WorldQuestionService {
    private static final int CHOICE_COUNT = 4;

    private final CountryApiClient countries;
    private final ObjectMapper json;

    public boolean isPractice() {
        return countries.isPractice();
    }

    public PreparedQuestion prepare(int levelNo, int roundNo) {
        List<Country> pool = new ArrayList<>(countries.countries());
        Collections.shuffle(pool);

        QuestionType type = questionType(levelNo, roundNo);
        Country answer = pool.get(0);
        boolean capitalAnswer = type == QuestionType.COUNTRY_TO_CAPITAL;
        String correct = capitalAnswer ? answer.capital() : answer.name();
        String image = type == QuestionType.FLAG_TO_COUNTRY ? answer.flagUrl() : null;

        return new PreparedQuestion(
                GameType.WORLD,
                type,
                prompt(type, answer),
                image,
                choices(pool, capitalAnswer),
                json.writeValueAsString(Map.of("choice", correct)));
    }

    private QuestionType questionType(int levelNo, int roundNo) {
        if (levelNo == 1) {
            return QuestionType.FLAG_TO_COUNTRY;
        }

        return switch (roundNo % 3) {
            case 0 -> QuestionType.CAPITAL_TO_COUNTRY;
            case 1 -> QuestionType.COUNTRY_TO_CAPITAL;
            default -> QuestionType.FLAG_TO_COUNTRY;
        };
    }

    private List<String> choices(List<Country> pool, boolean capitalAnswer) {
        LinkedHashSet<String> distinct = new LinkedHashSet<>();

        for (Country country : pool) {
            distinct.add(capitalAnswer ? country.capital() : country.name());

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
            default -> throw new IllegalStateException("Unsupported World question type");
        };
    }
}
