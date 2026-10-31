package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:accounts;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "mapandcatch.jwt.secret=01234567890123456789012345678901"
})
@Transactional
@AutoConfigureMockMvc
class AccountTests {
    @Autowired AuthService auth;
    @Autowired MockMvc mvc;

    @Test
    void usernamesAreCaseInsensitive() {
        ApiDtos.Token first = auth.register(new ApiDtos.Register("Imesh", "Imesh", "password123"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> auth.register(new ApiDtos.Register("imesh", "Other", "password123")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(first.playerId(), auth.login(new ApiDtos.Login("IMESH", "password123")).playerId());
        assertEquals("Imesh", auth.login(new ApiDtos.Login("imesh", "password123")).username());
    }

    @Test
    void passwordsOver72CharactersAreRejected() throws Exception {
        register("long1", "a".repeat(73)).andExpect(status().isBadRequest());
    }

    @Test
    void passwordsOver72BytesAreRejectedEvenWhenTheyAreShort() throws Exception {
        register("bytes1", "\u00e9".repeat(40))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Password is too long"));
    }

    @Test
    void aPasswordOfExactly72CharactersStillWorks() throws Exception {
        register("max72", "a".repeat(72)).andExpect(status().isOk());
    }

    @Test
    void aTooLongLoginPasswordIsRejectedWithoutAnError() throws Exception {
        String body = "{\"username\":\"someone\",\"password\":\"" + "a".repeat(73) + "\"}";

        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changingThePasswordEndsOlderSessions() throws Exception {
        ApiDtos.Token old = auth.register(new ApiDtos.Register("session", "Session", "password123"));
        mvc.perform(get("/me").header("Authorization", "Bearer " + old.token())).andExpect(status().isOk());

        mvc.perform(put("/me/password")
                        .header("Authorization", "Bearer " + old.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"password123\",\"newPassword\":\"newpassword456\"}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/me").header("Authorization", "Bearer " + old.token())).andExpect(status().isUnauthorized());

        ApiDtos.Token fresh = auth.login(new ApiDtos.Login("session", "newpassword456"));
        mvc.perform(get("/me").header("Authorization", "Bearer " + fresh.token())).andExpect(status().isOk());
    }

    private ResultActions register(String username, String password) throws Exception {
        String body = "{\"username\":\"" + username + "\",\"displayName\":\"Test\",\"password\":\"" + password + "\"}";
        return mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
