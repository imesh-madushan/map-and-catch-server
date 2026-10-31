package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.uob.mapandcatch.seed.LocalSeed;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;

/** The demo data must never exist in production, even when LOCAL_SEED is left on. */
@IntegrationTest
@TestPropertySource(properties = {"mapandcatch.environment=production", "mapandcatch.local.seed=true"})
class ProductionSeedTests {
    @Autowired ApplicationContext context;

    @Test
    void theDemoSeedDoesNotExistInProduction() {
        assertEquals(0, context.getBeanNamesForType(LocalSeed.class).length);
    }
}
