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
 * V8 on existing rows (round 13 brief U-d): migrate to V7, seed training points, migrate to V8, then check the old
 * row is untouched, the constraints of {@code cargo_demand_penalty_history}, the adapter's insert-if-absent and its
 * "newest row on or before a day" query. Plain JDBC.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DemandPenaltyMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();
    static final String INSERT = "INSERT INTO operations.cargo_demand_penalty_history (player_id,"
            + " effective_from_game_day, penalty_bp, changed_at) VALUES ('%s', '%s', %d, now())";
    static final String IF_ABSENT = INSERT + " ON CONFLICT (player_id, effective_from_game_day) DO NOTHING";

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("7").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO operations.training_points_history (player_id, effective_from_game_day,"
                    + " value_for_money, comfort, reliability, onboard_experience, extras, safety, changed_at)"
                    + " VALUES ('" + PLAYER + "', '2026-12-15', 10, 0, 0, 0, 0, 20, now())");
        }
        flyway("8").migrate();
    }

    @Test
    @Order(1) // the other test inserts rows
    void existingRowsAreUntouchedAndTheNewTableStartsEmpty() throws SQLException {
        assertThat(one("SELECT value_for_money + safety FROM operations.training_points_history WHERE player_id = '"
                + PLAYER + "'")).isEqualTo(30);
        assertThat(one("SELECT count(*) FROM operations.cargo_demand_penalty_history")).isZero();
    }

    @Test
    @Order(2)
    void oneRowPerPlayerAndDayInRangeAndTheNewestOnOrBeforeADayIsInForce() throws SQLException {
        UUID player = UUID.randomUUID();
        try (Connection c = connection(); var s = c.createStatement()) {
            assertThat(s.executeUpdate(IF_ABSENT.formatted(player, "2026-12-15", 400))).isEqualTo(1);
            assertThat(s.executeUpdate(IF_ABSENT.formatted(player, "2026-12-15", 100))).as("if absent").isZero();
            assertThat(s.executeUpdate(IF_ABSENT.formatted(player, "2026-12-18", 0))).isEqualTo(1);
            assertThat(fails(c, INSERT.formatted(player, "2026-12-15", 100))).as("primary key").isTrue();
            assertThat(fails(c, INSERT.formatted(player, "2026-12-20", -1))).isTrue();
            assertThat(fails(c, INSERT.formatted(player, "2026-12-20", 401))).isTrue();
        }
        String inForce = "SELECT penalty_bp FROM operations.cargo_demand_penalty_history WHERE player_id = '" + player
                + "' AND effective_from_game_day <= '%s' ORDER BY effective_from_game_day DESC LIMIT 1";
        assertThat(one(inForce.formatted("2026-12-17"))).isEqualTo(400);
        assertThat(one(inForce.formatted("2026-12-18"))).isZero();
    }

    static long one(String sql) throws SQLException {
        try (Connection c = connection(); ResultSet r = c.createStatement().executeQuery(sql)) {
            assertThat(r.next()).isTrue();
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
