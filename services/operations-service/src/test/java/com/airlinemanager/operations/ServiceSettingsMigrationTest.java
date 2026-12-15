package com.airlinemanager.operations;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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
 * V6 on existing rows (round 11 brief, "Tests CI must run"): migrate to V5, seed a spending level change, migrate to
 * the latest version, then check that the old row is untouched, the constraints of the two new tables, and the
 * "newest row per service on a day" query the persistence adapter runs. Plain JDBC, as {@code PayrollMigrationTest}.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ServiceSettingsMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("5").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO operations.spending_level_history (player_id, effective_from_game_day, level,"
                    + " changed_at_game) VALUES ('" + PLAYER + "', '2026-12-15', -100, '2026-12-14T09:00:00Z')");
        }
        flyway(null).migrate();
    }

    @Test
    @Order(1) // the other tests insert rows into the same database
    void existingRowsAreUntouchedAndTheNewTablesStartEmpty() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT level FROM operations.spending_level_history WHERE player_id = '"
                    + PLAYER + "'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getInt(1)).isEqualTo(-100);
            }
            try (ResultSet r = s.executeQuery("SELECT (SELECT count(*) FROM operations.service_setting_history)"
                    + " + (SELECT count(*) FROM operations.service_unlock)")) {
                r.next();
                assertThat(r.getLong(1)).isZero();
            }
        }
    }

    @Test
    void settingsAreMinusTwoToTwoOfKnownServicesOnePerServiceAndDay() throws SQLException {
        UUID player = UUID.randomUUID();
        String insert = "INSERT INTO operations.service_setting_history (player_id, service_id, effective_from_game_day,"
                + " setting, changed_at_game) VALUES ('" + player + "', '%s', '%s', %d, now())";
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate(insert.formatted("LOUNGES", "2026-12-15", 1));
            s.executeUpdate(insert.formatted("LOUNGES", "2026-12-17", -1));
            s.executeUpdate(insert.formatted("DESKS", "2026-12-15", 2));
            assertThat(ProgressionUpstreamMigrationTest.fails(c, insert.formatted("LOUNGES", "2026-12-15", 0)))
                    .as("PK").isTrue();
            assertThat(ProgressionUpstreamMigrationTest.fails(c, insert.formatted("LOUNGES", "2026-12-20", 3))).isTrue();
            assertThat(ProgressionUpstreamMigrationTest.fails(c, insert.formatted("CARGO_HOLD", "2026-12-20", 1))).isTrue();

            // the adapter's "in force on a day" query: the newest row per service with effective_from <= day
            try (ResultSet r = s.executeQuery("SELECT DISTINCT ON (service_id) service_id, setting"
                    + " FROM operations.service_setting_history WHERE player_id = '" + player + "'"
                    + " AND effective_from_game_day <= '2026-12-16' ORDER BY service_id, effective_from_game_day DESC")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("DESKS");
                assertThat(r.getInt(2)).isEqualTo(2);
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("LOUNGES");
                assertThat(r.getInt(2)).isEqualTo(1);
                assertThat(r.next()).isFalse();
            }
        }
    }

    @Test
    void anUnlockIsInsertedOnceAndHasASide() throws SQLException {
        UUID player = UUID.randomUUID();
        String insert = "INSERT INTO operations.service_unlock (player_id, service_id, side, research_id, completed_at)"
                + " VALUES ('" + player + "', 'LOUNGES', '%s', 'SRV-LOUNGES-%1$s', now())"
                + " ON CONFLICT (player_id, service_id, side) DO NOTHING";
        try (Connection c = connection(); var s = c.createStatement()) {
            assertThat(s.executeUpdate(insert.formatted("PREMIUM"))).isEqualTo(1);
            assertThat(s.executeUpdate(insert.formatted("PREMIUM"))).as("insert if absent").isZero();
            assertThat(s.executeUpdate(insert.formatted("BUDGET"))).isEqualTo(1);
            assertThat(ProgressionUpstreamMigrationTest.fails(c, insert.formatted("LUXURY"))).isTrue();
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
