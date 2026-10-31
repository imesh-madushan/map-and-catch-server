package com.uob.mapandcatch;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "mapandcatch.cors.allowed-origins=https://game.example.com")
class CorsConfigTests {
    @Autowired MockMvc mvc;

    @Test
    void theConfiguredOriginIsAllowedAndTheLocalOneIsNot() throws Exception {
        preflight("https://game.example.com")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://game.example.com"));
        preflight("http://localhost:5173").andExpect(status().isForbidden());
    }

    private ResultActions preflight(String origin) throws Exception {
        return mvc.perform(options("/levels")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization"));
    }
}
