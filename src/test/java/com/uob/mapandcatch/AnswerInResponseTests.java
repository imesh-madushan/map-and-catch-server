package com.uob.mapandcatch;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** In production the correct answer never leaves the server. */
@IntegrationTest
@Transactional
@AutoConfigureMockMvc
class AnswerInResponseTests {
    @Autowired MockMvc mvc;
    @Autowired AuthService auth;

    @MockitoBean CountryApiClient countries;

    @BeforeEach
    void countries() {
        when(countries.countries()).thenReturn(AnswerFlow.COUNTRIES);
    }

    @Test
    void productionNeverSendsTheAnswer() throws Exception {
        String token = auth.register(new ApiDtos.Register("prod-answer", "Prod", "password123")).token();

        String started = mvc.perform(post("/levels/1/start").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString();
        long roundId = ((Number) JsonPath.read(started, "$.question.id")).longValue();

        mvc.perform(post("/game/rounds/" + roundId + "/ready").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.question.options").isNotEmpty())
                .andExpect(jsonPath("$.question.answer").doesNotExist());
    }
}

/** Shared sample countries for the answer tests. */
final class AnswerFlow {
    static final List<CountryApiClient.Country> COUNTRIES = List.of(
            new CountryApiClient.Country("Germany", "Berlin", "https://example.test/de.png", "Europe", "Euro"),
            new CountryApiClient.Country("Japan", "Tokyo", "https://example.test/jp.png", "Asia", "Japanese yen"),
            new CountryApiClient.Country("Kenya", "Nairobi", "https://example.test/ke.png", "Africa", "Kenyan shilling"),
            new CountryApiClient.Country("Canada", "Ottawa", "https://example.test/ca.png", "Americas", "Canadian dollar"));

    private AnswerFlow() {}
}
