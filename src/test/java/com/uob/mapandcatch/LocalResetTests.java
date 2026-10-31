package com.uob.mapandcatch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.uob.mapandcatch.config.DatabaseBootstrapInitializer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

@IntegrationTest
class LocalResetTests {
    private static final String NAME = "map_and_catch_resettest_local";

    @Autowired Environment real;

    private String host() {
        return "jdbc:postgresql://" + real.getRequiredProperty("DB_HOST") + ":" + real.getRequiredProperty("DB_PORT") + "/";
    }

    @BeforeEach
    @AfterEach
    void dropTestDatabase() throws SQLException {
        try (Connection connection = connect("postgres"); Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS \"" + NAME + "\" WITH (FORCE)");
        }
    }

    @Test
    void resetEmptiesTheLocalDatabase() throws Exception {
        start("local", false);
        createMarkerTable();

        start("local", false);
        assertEquals(1, markerTables(), "a normal start keeps the local data");

        start("local", true);
        assertEquals(0, markerTables(), "LOCAL_RESET starts the local database empty again");
    }

    @Test
    void resetIsIgnoredInProduction() throws Exception {
        start("local", false);
        createMarkerTable();

        start("production", true);
        assertEquals(1, markerTables());
    }

    private void start(String mode, boolean reset) {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", host() + NAME)
                .withProperty("spring.datasource.username", real.getRequiredProperty("spring.datasource.username"))
                .withProperty("spring.datasource.password", real.getRequiredProperty("spring.datasource.password"))
                .withProperty("mapandcatch.environment", mode)
                .withProperty("mapandcatch.local.reset", String.valueOf(reset));
        GenericApplicationContext context = new GenericApplicationContext();
        context.setEnvironment(environment);
        new DatabaseBootstrapInitializer().initialize(context);
    }

    private void createMarkerTable() throws SQLException {
        try (Connection connection = connect(NAME); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE marker (id INT)");
        }
    }

    private int markerTables() throws SQLException {
        try (Connection connection = connect(NAME);
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(
                        "SELECT count(*) FROM information_schema.tables WHERE table_name = 'marker'")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private Connection connect(String database) throws SQLException {
        return DriverManager.getConnection(
                host() + database,
                real.getRequiredProperty("spring.datasource.username"),
                real.getRequiredProperty("spring.datasource.password"));
    }
}
