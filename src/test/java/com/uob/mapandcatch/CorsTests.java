package com.uob.mapandcatch;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
@AutoConfigureMockMvc
class CorsTests {
    @Autowired MockMvc mvc;

    @Test
    void theLocalFrontendOriginsAreAllowedByDefault() throws Exception {
        preflight("http://localhost:5173")
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        preflight("http://127.0.0.1:5173").andExpect(status().isOk());
    }

    @Test
    void otherOriginsAreRejected() throws Exception {
        preflight("https://evil.example").andExpect(status().isForbidden());
    }

    private ResultActions preflight(String origin) throws Exception {
        return mvc.perform(options("/levels")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization"));
    }
}
