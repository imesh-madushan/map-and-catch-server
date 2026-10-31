package com.uob.mapandcatch;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.uob.mapandcatch.dto.ApiDtos;
import com.uob.mapandcatch.service.AuthService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

@IntegrationTest
@Transactional
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "mapandcatch.rate-limit.auth-per-minute=3",
        "mapandcatch.rate-limit.game-per-minute=3"
})
class RateLimitTests {
    @Autowired AuthService auth;
    @Autowired MockMvc mvc;

    @Test
    void loginIsLimitedPerClientAddress() throws Exception {
        for (int i = 0; i < 3; i++) {
            login("10.0.0.1").andExpect(status().isUnauthorized());
        }

        login("10.0.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        login("10.0.0.2").andExpect(status().isUnauthorized());
    }

    @Test
    void gameRequestsAreLimitedPerPlayer() throws Exception {
        ApiDtos.Token busy = auth.register(new ApiDtos.Register("busy", "Busy", "password123"));
        ApiDtos.Token calm = auth.register(new ApiDtos.Register("calm", "Calm", "password123"));

        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/levels").header("Authorization", "Bearer " + busy.token())).andExpect(status().isOk());
        }

        mvc.perform(get("/levels").header("Authorization", "Bearer " + busy.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        mvc.perform(get("/levels").header("Authorization", "Bearer " + calm.token())).andExpect(status().isOk());
    }

    private ResultActions login(String address) throws Exception {
        RequestPostProcessor from = request -> {
            request.setRemoteAddr(address);
            return request;
        };

        return mvc.perform(post("/auth/login")
                .with(from)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"nobody\",\"password\":\"wrongpassword\"}"));
    }
}
