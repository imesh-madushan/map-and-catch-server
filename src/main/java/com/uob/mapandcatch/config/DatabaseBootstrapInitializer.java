package com.uob.mapandcatch.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates the local PostgreSQL database before Flyway creates its tables. */
public final class DatabaseBootstrapInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    private static final Logger log = LoggerFactory.getLogger(DatabaseBootstrapInitializer.class);
    private static final String URL_PREFIX = "jdbc:postgresql://";

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        Environment environment = context.getEnvironment();
        if (!environment.getProperty("mapandcatch.database.create-if-missing", Boolean.class, true)) {
            return;
        }

        String targetUrl = environment.getProperty("spring.datasource.url");
        if (targetUrl == null || !targetUrl.startsWith(URL_PREFIX)) {
            return;
        }

        String username = environment.getRequiredProperty("spring.datasource.username");
        String password = environment.getRequiredProperty("spring.datasource.password");

        if (environment.getProperty("mapandcatch.local.reset", Boolean.class, false)) {
            resetLocalDatabase(environment.getProperty("mapandcatch.environment", ""), parseTarget(targetUrl), username, password);
        }

        try (Connection ignored = DriverManager.getConnection(targetUrl, username, password)) {
            return;
        }
        catch (SQLException error) {
            if (!"3D000".equals(error.getSQLState())) {
                throw new IllegalStateException(
                        "Cannot connect to PostgreSQL. Check that the server is running and the .env credentials are correct.",
                        error);
            }
        }

        TargetDatabase target = parseTarget(targetUrl);
        try (Connection connection = DriverManager.getConnection(target.maintenanceUrl(), username, password)) {
            if (databaseExists(connection, target.name())) {
                return;
            }

            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE \"" + target.name() + "\"");
            }
            catch (SQLException error) {
                // Another application instance may have created it after the existence check.
                if (!"42P04".equals(error.getSQLState())) {
                    throw error;
                }
            }
        }
        catch (SQLException error) {
            throw new IllegalStateException(
                    "Cannot create database '" + target.name() + "'. The PostgreSQL account needs CREATEDB permission.",
                    error);
        }
    }

    /** Drops the local database so it is created empty again. Only ever touches a database named *_local in local mode. */
    private static void resetLocalDatabase(String mode, TargetDatabase target, String username, String password) {
        if (!"local".equalsIgnoreCase(mode) || !target.name().endsWith("_local")) {
            log.warn("LOCAL_RESET is ignored because the server is not running in local mode.");
            return;
        }

        try (Connection connection = DriverManager.getConnection(target.maintenanceUrl(), username, password);
                Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS \"" + target.name() + "\" WITH (FORCE)");
            log.warn("LOCAL_RESET: dropped database '{}'. It is created empty again now. Remove LOCAL_RESET before the next start.", target.name());
        }
        catch (SQLException error) {
            throw new IllegalStateException("Cannot reset the local database '" + target.name() + "'.", error);
        }
    }

    private static boolean databaseExists(Connection connection, String name) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            statement.setString(1, name);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    private static TargetDatabase parseTarget(String url) {
        int question = url.indexOf('?');
        String path = question < 0 ? url : url.substring(0, question);
        int slash = path.indexOf('/', URL_PREFIX.length());
        if (slash < 0) {
            throw new IllegalStateException("PostgreSQL JDBC URL must include a database name");
        }
        String name = path.substring(slash + 1);
        if (!name.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) {
            throw new IllegalStateException("Database name must be a simple PostgreSQL identifier");
        }
        String query = question < 0 ? "" : url.substring(question);
        return new TargetDatabase(name, path.substring(0, slash + 1) + "postgres" + query);
    }

    private record TargetDatabase(String name, String maintenanceUrl) {}
}
