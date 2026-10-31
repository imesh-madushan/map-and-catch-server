package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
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

    @Test
    void usernamesAreCaseInsensitive() {
        ApiDtos.Token first = auth.register(new ApiDtos.Register("Imesh", "Imesh", "password123"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> auth.register(new ApiDtos.Register("imesh", "Other", "password123")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(first.playerId(), auth.login(new ApiDtos.Login("IMESH", "password123")).playerId());
        assertEquals("Imesh", auth.login(new ApiDtos.Login("imesh", "password123")).username());
    }
}
