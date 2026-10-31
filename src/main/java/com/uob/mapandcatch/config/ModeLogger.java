package com.uob.mapandcatch.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Says at startup which mode the server runs in, so nobody has to guess. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModeLogger {
    private final Environment environment;

    @EventListener(ApplicationReadyEvent.class)
    public void logMode() {
        String url = environment.getProperty("spring.datasource.url", "");
        String database = url.substring(url.lastIndexOf('/') + 1);

        if ("local".equalsIgnoreCase(environment.getProperty("mapandcatch.environment"))) {
            log.info("LOCAL MODE: correct answers are sent to the browser, database '{}'. Local play never counts on the leaderboard.", database);
        }
        else {
            log.info("PRODUCTION MODE: real country API, database '{}'.", database);
        }
    }
}
