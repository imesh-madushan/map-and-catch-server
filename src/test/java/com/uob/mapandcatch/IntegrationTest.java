package com.uob.mapandcatch;

import com.uob.mapandcatch.config.DatabaseBootstrapInitializer;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runs the whole application against the map_and_catch_test PostgreSQL database.
 * The database is created if missing and Flyway applies every migration, so the migrations are tested too.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = DatabaseBootstrapInitializer.class)
public @interface IntegrationTest {}
