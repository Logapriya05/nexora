package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.support.PostgresContainerConfig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.PostgreSQLContainer;

/** Migration paths that the application tests (always a fresh database plus seed) do not cover. */
class MigrationIT {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresContainerConfig.IMAGE);

    @BeforeAll
    static void start() {
        POSTGRES.start();
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @Test
    void migrationsDoNotDependOnTheDemoSeed() throws SQLException {
        createDatabase("no_seed");
        Flyway flyway = flyway("no_seed", "classpath:db/migration");
        assertThat(flyway.migrate().success).isTrue();
        flyway.validate();
    }

    /** D9: a database created on Day 1 already has V1 and V100, so later migrations arrive out of order. */
    @Test
    void dayOneDatabaseUpgradesOutOfOrder(@TempDir Path dayOne) throws IOException, SQLException {
        createDatabase("day_one");
        copy("db/migration/V1__core_schema.sql", dayOne);
        copy("db/seed/V100__demo_seed.sql", dayOne);
        assertThat(flyway("day_one", "filesystem:" + dayOne).migrate().migrationsExecuted).isEqualTo(2);

        Flyway today = flyway("day_one", "classpath:db/migration", "classpath:db/seed");
        today.migrate();
        today.validate();

        List<String> applied = Arrays.stream(today.info().applied()).map(MigrationInfo::getScript).toList();
        assertThat(applied).contains("V1__core_schema.sql", "V2__ingestion_matching.sql", "V102__demo_store_costs.sql");
        assertThat(today.info().pending()).isEmpty();
    }

    /** Separate databases, not schemas: an extension such as pg_trgm is installed once per database. */
    private static void createDatabase(String name) throws SQLException {
        try (Connection connection = POSTGRES.createConnection(""); Statement statement = connection.createStatement()) {
            statement.execute("create database " + name);
        }
    }

    private static Flyway flyway(String database, String... locations) {
        String url = "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getFirstMappedPort() + "/" + database;
        return Flyway.configure()
                .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations(locations)
                .outOfOrder(true)
                .load();
    }

    private static void copy(String resource, Path directory) throws IOException {
        try (InputStream in = MigrationIT.class.getClassLoader().getResourceAsStream(resource)) {
            Files.copy(in, directory.resolve(Path.of(resource).getFileName()));
        }
    }
}
