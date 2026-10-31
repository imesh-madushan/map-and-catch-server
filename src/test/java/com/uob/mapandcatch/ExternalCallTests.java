package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

import com.uob.mapandcatch.client.CountryApiClient;
import com.uob.mapandcatch.client.FishApiClient;
import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.entity.Player;
import com.uob.mapandcatch.enums.RoundStatus;
import com.uob.mapandcatch.repository.GameRoundRepository;
import com.uob.mapandcatch.repository.PlayerRepository;
import com.uob.mapandcatch.service.BonusService;
import com.uob.mapandcatch.service.GameService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

// No @Transactional here, so the service decides when transactions start and end.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:externalcalls;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "mapandcatch.jwt.secret=01234567890123456789012345678901"
})
class ExternalCallTests {
    private static final List<CountryApiClient.Country> COUNTRIES = List.of(
            new CountryApiClient.Country("Germany", "Berlin", "https://example.test/de.png"),
            new CountryApiClient.Country("France", "Paris", "https://example.test/fr.png"),
            new CountryApiClient.Country("Japan", "Tokyo", "https://example.test/jp.png"),
            new CountryApiClient.Country("Canada", "Ottawa", "https://example.test/ca.png"));

    @Autowired JdbcTemplate jdbc;
    @Autowired PlayerRepository players;
    @Autowired GameRoundRepository rounds;
    @Autowired GameService game;
    @Autowired BonusService bonus;

    @MockitoBean CountryApiClient countries;
    @MockitoBean FishApiClient fish;

    @BeforeEach
    void seed() {
        jdbc.update("INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                + " created_at) VALUES (1,1,'NORMAL',3,40,5,50,50,2,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO level (id, level_no, type, required_correct, seconds_per_round,"
                + " starting_hearts, base_points, time_bonus_points, bonus_after_correct,"
                + " created_at) VALUES (6,NULL,'BONUS',1,10,NULL,50,200,NULL,CURRENT_TIMESTAMP)");
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM round_guess");
        jdbc.update("DELETE FROM game_round");
        jdbc.update("DELETE FROM player_level");
        jdbc.update("DELETE FROM player");
        jdbc.update("DELETE FROM level");
    }

    @Test
    void countryApiIsCalledOutsideATransaction() {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        when(countries.countries()).thenAnswer(call -> {
            inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return COUNTRIES;
        });
        Player player = players.save(new Player("country", "Country", "not-used-here"));

        ApiDtos.GameState state = game.start(player.getId(), 1);

        assertFalse(inTransaction.get());
        assertEquals(RoundStatus.PREPARED, state.question().status());
    }

    @Test
    void fishApiIsCalledOutsideATransaction() {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        when(countries.countries()).thenReturn(COUNTRIES);
        when(fish.fetch()).thenAnswer(call -> {
            inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return new FishApiClient.FishQuestion("https://example.test/fish.png", 2, 3);
        });
        Player player = players.save(new Player("fish", "Fish", "not-used-here"));
        answerCorrectly(player, "req-1");
        answerCorrectly(player, "req-2");

        ApiDtos.GameState state = bonus.play(player.getId(), 1);

        assertFalse(inTransaction.get());
        assertEquals(RoundStatus.PREPARED, state.question().status());
        assertEquals(5, state.heartsRemaining());
    }

    @Test
    void failedQuestionLoadKeepsTheAttemptButCostsNoHearts() {
        when(countries.countries()).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
        Player player = players.save(new Player("down", "Down", "not-used-here"));

        assertThrows(ResponseStatusException.class, () -> game.start(player.getId(), 1));
        assertEquals(0, rounds.count());

        doReturn(COUNTRIES).when(countries).countries();
        ApiDtos.GameState state = game.start(player.getId(), 1);

        assertNotNull(state.question());
        assertEquals(5, state.heartsRemaining());
        assertEquals(1, rounds.count());
    }

    private void answerCorrectly(Player player, String requestId) {
        long roundId = game.start(player.getId(), 1).question().id();
        game.ready(player.getId(), roundId);
        String json = rounds.findById(roundId).orElseThrow().getAnswerData();
        String right = json.substring(json.indexOf(':') + 2, json.length() - 2);
        game.answerWorld(player.getId(), new ApiDtos.WorldAnswer(roundId, right, requestId));
    }
}
