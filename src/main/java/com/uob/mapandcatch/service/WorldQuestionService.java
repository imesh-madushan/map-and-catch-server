package com.uob.mapandcatch.service;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.CountryApiClient.Country;
import com.uob.mapandcatch.enums.GameType;
import com.uob.mapandcatch.enums.QuestionType;

import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class WorldQuestionService {

    private final CountryApiClient countries;

    private final ObjectMapper json;

    public WorldQuestionService(CountryApiClient countries, ObjectMapper json) {
        this.countries = countries;
        this.json = json;
    }

    public PreparedQuestion prepare(int levelNo, int roundNo) {
        List<Country> pool = new ArrayList<>(countries.countries());
        Collections.shuffle(pool);
        QuestionType type =
                levelNo == 1
                        ? QuestionType.FLAG_TO_COUNTRY
                        : switch (roundNo % 3) {
                            case 0 -> QuestionType.CAPITAL_TO_COUNTRY;
                            case 1 -> QuestionType.COUNTRY_TO_CAPITAL;
                            default -> QuestionType.FLAG_TO_COUNTRY;
                        };
        Country answer = pool.get(0);
        boolean capitalAnswer = type == QuestionType.COUNTRY_TO_CAPITAL;
        LinkedHashSet<String> choices = new LinkedHashSet<>();
        for (Country country : pool) {
            choices.add(capitalAnswer ? country.capital() : country.name());
            if (choices.size() == 4) {
                break;
            }
        }
        if (choices.size() < 4) {
            throw new IllegalStateException("Not enough distinct country answers");
        }
        List<String> options = new ArrayList<>(choices);
        Collections.shuffle(options);
        String prompt =
                switch (type) {
                    case FLAG_TO_COUNTRY -> "Which country has this flag?";
                    case CAPITAL_TO_COUNTRY ->
                            "Which country has " + answer.capital() + " as its capital?";
                    case COUNTRY_TO_CAPITAL -> "What is the capital of " + answer.name() + "?";
                    default -> throw new IllegalStateException("Unsupported World question type");
                };
        String image = type == QuestionType.FLAG_TO_COUNTRY ? answer.flagUrl() : null;
        try {
            return new PreparedQuestion(
                    GameType.WORLD,
                    type,
                    prompt,
                    image,
                    options,
                    json.writeValueAsString(
                            Map.of("choice", capitalAnswer ? answer.capital() : answer.name())));
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }
}
