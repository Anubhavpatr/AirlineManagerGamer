package com.airlinemanager.operations;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V7 on existing rows (round 12 brief, "Tests CI must run"): migrate to V6, seed a service setting, migrate to the
 * latest version, then check the old row is untouched, the constraints of {@code training_points_history}, the
 * adapter's insert-if-absent and its "newest row on or before a day" query. Plain JDBC, as
 * {@code ServiceSettingsMigrationTest}.
 */
@Tag("integration")
@Testcontainers
class TrainingPointsMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();
    static final String INSERT = "INSERT INTO operations.training_points_history (player_id, effective_from_game_day,"
            + " value_for_money, comfort, reliability, onboard_experience, extras, safety, changed_at)"
            + " VALUES ('%s', '%s', %d, 0, 0, 0, 0, %d, now()) ON CONFLICT (player_id, effective_from_game_day) DO NOTHING";

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("6").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO operations.service_setting_history (player_id, service_id,"
                    + " effective_from_game_day, setting, changed_at_game) VALUES ('" + PLAYER
                    + "', 'LOUNGES', '2026-12-15', 1, '2026-12-14T09:00:00Z')");
        }
        flyway(null).migrate();
    }

    @Test
    void existingRowsAreUntouchedAndTheNewTableStartsEmpty() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT setting FROM operations.service_setting_history"
                    + " WHERE player_id = '" + PLAYER + "'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getInt(1)).isEqualTo(1);
            }
            try (ResultSet r = s.executeQuery("SELECT count(*) FROM operations.training_points_history")) {
                r.next();
                assertThat(r.getLong(1)).isZero();
            }
        }
    }

    @Test
    void oneRowPerPlayerAndDayPointsNeverNegativeAndTheNewestOnOrBeforeADayIsInForce() throws SQLException {
        UUID player = UUID.randomUUID();
        try (Connection c = connection(); var s = c.createStatement()) {
            assertThat(s.executeUpdate(INSERT.formatted(player, "2026-12-15", 10, 20))).isEqualTo(1);
            assertThat(s.executeUpdate(INSERT.formatted(player, "2026-12-15", 99, 99))).as("insert if absent").isZero();
            assertThat(s.executeUpdate(INSERT.formatted(player, "2026-12-18", 0, 0))).isEqualTo(1);
            assertThat(ProgressionUpstreamMigrationTest.fails(c, INSERT.formatted(player, "2026-12-20", -1, 0)))
                    .isTrue();
            try (ResultSet r = s.executeQuery("SELECT value_for_money, safety FROM operations.training_points_history"
                    + " WHERE player_id = '" + player + "' AND effective_from_game_day <= '2026-12-17'"
                    + " ORDER BY effective_from_game_day DESC LIMIT 1")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getInt(1)).isEqualTo(10);
                assertThat(r.getInt(2)).isEqualTo(20);
            }
        }
    }

    static Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("operations").defaultSchema("operations")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=operations", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
