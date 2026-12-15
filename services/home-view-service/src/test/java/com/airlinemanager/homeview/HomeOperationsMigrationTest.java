package com.airlinemanager.homeview;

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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code V8__home_operations.sql} on round 6 data (ADR 0023): migrate an empty schema to V7, seed a
 * dashboard and fleet counters, migrate to the latest version, and check that the old rows are
 * untouched, that {@code home_operations} starts empty (every player's block is {@code null}) and
 * that its checks hold. Plain JDBC: only the schema is under test.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class HomeOperationsMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("7").migrate();
        try (Connection c = connection()) {
            try (PreparedStatement s = c.prepareStatement("INSERT INTO home_view.home_fleet (player_id, aircraft_count,"
                    + " unassigned_count, on_order, event_at) VALUES (?, 3, 1, 2, ?)")) {
                s.setObject(1, PLAYER);
                s.setTimestamp(2, Timestamp.from(T0));
                s.executeUpdate();
            }
        }
        flyway(null).migrate();
    }

    @Test
    @Order(1) // the other tests insert rows into the same database
    void existingRowsAreUntouchedAndNoPlayerHasAResultYet() throws SQLException {
        try (Connection c = connection()) {
            assertThat(count(c, "SELECT count(*) FROM home_view.home_fleet WHERE player_id = '" + PLAYER
                    + "' AND aircraft_count = 3 AND on_order = 2")).isEqualTo(1);
            assertThat(count(c, "SELECT count(*) FROM home_view.home_operations")).isZero();
        }
    }

    @Test
    void theTableGuardsItsRows() throws SQLException {
        try (Connection c = connection()) {
            UUID settled = UUID.randomUUID();
            assertThat(fails(c, "INSERT INTO home_view.home_operations VALUES ('" + settled
                    + "', '2066-09-11', 120500, 98250, 22250, false, now())")).isFalse();
            assertThat(fails(c, "INSERT INTO home_view.home_operations VALUES ('" + settled
                    + "', '2066-09-12', 1, 1, 0, false, now())")).as("one row per player").isTrue();
            assertThat(fails(c, "INSERT INTO home_view.home_operations VALUES ('" + UUID.randomUUID()
                    + "', '2066-09-12', NULL, NULL, -4100, true, now())")).as("unpaid day").isFalse();
            assertThat(fails(c, "INSERT INTO home_view.home_operations VALUES ('" + UUID.randomUUID()
                    + "', '2066-09-12', NULL, NULL, 0, false, now())")).as("settled needs figures").isTrue();
            assertThat(fails(c, "INSERT INTO home_view.home_operations VALUES ('" + UUID.randomUUID()
                    + "', NULL, 1, 1, 0, false, now())")).as("game day required").isTrue();
        }
    }

    static long count(Connection c, String sql) throws SQLException {
        try (var s = c.createStatement(); ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }

    static boolean fails(Connection c, String sql) {
        try (var s = c.createStatement()) {
            s.executeUpdate(sql);
            return false;
        } catch (SQLException e) {
            return true;
        }
    }

    static Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("home_view").defaultSchema("home_view")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=home_view", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
