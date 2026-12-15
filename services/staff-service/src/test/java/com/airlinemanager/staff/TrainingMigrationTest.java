package com.airlinemanager.staff;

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
 * Staff V2 on existing rows (round 12 brief, "Tests CI must run"): migrate to V1, seed a round 10 workforce with 10
 * permanent workers and a hiring, migrate to the latest version, then check that the permanent workers became
 * recruits with the default level wages, that the levels must add up, and the {@code training_request} constraints
 * (one pending training per player, the area and step lists, workers 1..1000). Plain JDBC.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TrainingMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("1").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO workforce (player_id, hub_jobs, route_jobs, aircraft_jobs, permanent_workers,"
                    + " agency_wage, permanent_wage, hiring_cost, daily_payroll, updated_at) VALUES ('" + PLAYER
                    + "', 25, 6, 6, 10, 120, 60, 300, 3840, now())");
            s.executeUpdate("INSERT INTO hiring_request (request_id, player_id, workers, cost, status, requested_at,"
                    + " resolved_at, hired) VALUES ('" + UUID.randomUUID() + "', '" + PLAYER
                    + "', 10, 3000, 'HIRED', now(), now(), 10)");
        }
        flyway(null).migrate();
    }

    @Test
    @Order(1) // the other tests insert rows into the same database
    void roundTenPermanentWorkersBecomeRecruits() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT permanent_workers, recruits, entry_ground + entry_cabin"
                     + " + entry_commercial + entry_technical, professional_ground + professional_cabin"
                     + " + professional_commercial + professional_technical, managers, entry_wage, professional_wage,"
                     + " manager_wage, daily_payroll FROM workforce WHERE player_id = '" + PLAYER + "'")) {
            assertThat(r.next()).isTrue();
            assertThat(r.getInt(1)).isEqualTo(10);
            assertThat(r.getInt(2)).isEqualTo(10);
            assertThat(r.getInt(3)).isZero();
            assertThat(r.getInt(4)).isZero();
            assertThat(r.getInt(5)).isZero();
            assertThat(r.getLong(6)).isEqualTo(70);
            assertThat(r.getLong(7)).isEqualTo(85);
            assertThat(r.getLong(8)).isEqualTo(160);
            assertThat(r.getLong(9)).isEqualTo(3_840); // unchanged: recruits keep the round 10 wage
        }
        try (Connection c = connection(); var s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT count(*) FROM training_request")) {
            r.next();
            assertThat(r.getLong(1)).isZero();
        }
    }

    @Test
    void theLevelsMustAddUpToThePermanentWorkers() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            assertThat(fails(c, "UPDATE workforce SET recruits = 9 WHERE player_id = '" + PLAYER + "'")).isTrue();
            assertThat(s.executeUpdate("UPDATE workforce SET recruits = 8, entry_ground = 1, managers = 1"
                    + " WHERE player_id = '" + PLAYER + "'")).isEqualTo(1);
            assertThat(s.executeUpdate("UPDATE workforce SET recruits = 10, entry_ground = 0, managers = 0"
                    + " WHERE player_id = '" + PLAYER + "'")).isEqualTo(1);
        }
    }

    @Test
    void oneTrainingWaitsForTheWalletPerPlayerAndTheValuesAreChecked() throws SQLException {
        String insert = "INSERT INTO training_request (request_id, player_id, area, step, workers, cost, status,"
                + " requested_at, resolved_at) VALUES ('%s', '" + PLAYER + "', '%s', '%s', %d, 4000, '%s', now(), %s)";
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate(insert.formatted(UUID.randomUUID(), "GROUND", "ENTRY", 10, "PAYMENT_PENDING", "NULL"));
            assertThat(fails(c, insert.formatted(UUID.randomUUID(), "CABIN", "ENTRY", 1, "PAYMENT_PENDING", "NULL")))
                    .as("one pending per player").isTrue();
            s.executeUpdate(insert.formatted(UUID.randomUUID(), "CABIN", "ENTRY", 1, "REJECTED", "now()"));
            assertThat(fails(c, insert.formatted(UUID.randomUUID(), "MOON", "ENTRY", 1, "REJECTED", "now()"))).isTrue();
            assertThat(fails(c, insert.formatted(UUID.randomUUID(), "GROUND", "CAPTAIN", 1, "REJECTED", "now()")))
                    .isTrue();
            assertThat(fails(c, insert.formatted(UUID.randomUUID(), "GROUND", "ENTRY", 1001, "REJECTED", "now()")))
                    .isTrue();
            assertThat(fails(c, insert.formatted(UUID.randomUUID(), "GROUND", "ENTRY", 1, "TRAINED", "NULL")))
                    .as("a resolved training has resolved_at").isTrue();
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
                .schemas("staff").defaultSchema("staff")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=staff", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
