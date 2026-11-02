package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

/** The production settings: the cookie is Secure and, for a web app on another site, SameSite=None. */
@IntegrationTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"mapandcatch.cookie.secure=true", "mapandcatch.cookie.same-site=None"})
class SecureCookieTests {
    @Autowired MockMvc mvc;

    @Test
    void theCookieFollowsTheConfiguredFlags() throws Exception {
        String username = "sc" + UUID.randomUUID().toString().substring(0, 8);

        String header = mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"displayName\":\"Secure\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("Set-Cookie");

        assertTrue(header.contains("Secure"), header);
        assertTrue(header.contains("SameSite=None"), header);
        assertTrue(header.contains("HttpOnly"), header);
    }
}
