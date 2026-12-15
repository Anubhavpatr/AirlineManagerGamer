package com.airlinemanager.fleet;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V7 on seeded data (round 8, brief section C.1, ADR 0028): migrate to V4, seed an aircraft of a model that V7
 * gates (owned before the gate existed), migrate to the latest version, then check the gate column of every
 * catalogue model, that the owned aircraft is untouched, and the constraints of {@code player_unlocked_model}.
 * Plain JDBC: there is no application here, only the schema.
 */
@Tag("integration")
@Testcontainers
class ModelUnlockMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final UUID OWNED = UUID.randomUUID();
    static final UUID OWNER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("4").migrate();
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement("INSERT INTO fleet.aircraft (aircraft_id, player_id, model_id,"
                     + " model_name, range_km, cruise_kmh, category, cabin_units, max_business, max_first, registration,"
                     + " price, economy_seats, business_seats, first_seats, status, banked_flown_minutes,"
                     + " segment_started_at, age_started_at, ordered_at, delivered_at) VALUES (?, ?, 'NS-260',"
                     + " 'Norrsky Fjord 260', 9800, 860, 8, 280, 48, 20, 'AM-OWN1', 9500000, 200, 20, 0, 'IN_SERVICE', 0,"
                     + " ?, ?, ?, ?)")) {
            s.setObject(1, OWNED);
            s.setObject(2, OWNER);
            Timestamp t0 = Timestamp.from(T0);
            s.setTimestamp(3, t0);
            s.setTimestamp(4, t0);
            s.setTimestamp(5, t0);
            s.setTimestamp(6, t0);
            s.executeUpdate();
        }
        flyway(null).migrate();
    }

    @Test
    void theNineModelsAreGatedByTheirResearchAndTheThreeSmallestAreOpen() throws SQLException {
        Map<String, String> gates = new LinkedHashMap<>();
        try (Connection c = connection();
             ResultSet r = c.createStatement().executeQuery(
                     "SELECT model_id, unlock_research_id FROM fleet.aircraft_model WHERE cargo_tonnes = 0"
                             + " ORDER BY price, model_id")) {
            while (r.next()) {
                gates.put(r.getString(1), r.getString(2));
            }
        }
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("KS-40", null);
        expected.put("KS-70", null);
        expected.put("AL-100", null);
        for (String model : new String[]{"AL-140", "MR-170", "MR-200", "NS-230", "NS-260", "MR-300", "AL-330",
                "NS-400", "MR-500"}) {
            expected.put(model, "AIR-" + model);
        }
        assertThat(gates).containsExactlyEntriesOf(expected);
    }

    @Test
    void anAircraftOwnedBeforeTheGateIsUntouched() throws SQLException {
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT model_id, status, player_id FROM fleet.aircraft WHERE aircraft_id = ?")) {
            s.setObject(1, OWNED);
            try (ResultSet r = s.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("NS-260");
                assertThat(r.getString(2)).isEqualTo("IN_SERVICE");
                assertThat(r.getObject(3)).isEqualTo(OWNER);
            }
        }
    }

    @Test
    void theUnlockTableStartsEmptyAndGuardsItsRows() throws SQLException {
        try (Connection c = connection()) {
            try (ResultSet r = c.createStatement().executeQuery("SELECT count(*) FROM fleet.player_unlocked_model")) {
                r.next();
                assertThat(r.getLong(1)).isZero();
            }
            UUID player = UUID.randomUUID();
            String insert = "INSERT INTO fleet.player_unlocked_model (player_id, model_id, research_id, unlocked_at)"
                    + " VALUES ('" + player + "', '%s', 'AIR-%s', now())";
            assertThat(fails(c, insert.formatted("MR-170", "MR-170"))).isFalse();
            assertThat(fails(c, insert.formatted("MR-170", "MR-170"))).as("primary key (player_id, model_id)").isTrue();
            assertThat(fails(c, insert.formatted("ZZ-999", "ZZ-999"))).as("foreign key to aircraft_model").isTrue();
            try (var s = c.createStatement()) {
                assertThat(s.executeUpdate("INSERT INTO fleet.player_unlocked_model"
                        + " (player_id, model_id, research_id, unlocked_at) VALUES ('" + player + "', 'MR-170', NULL, now())"
                        + " ON CONFLICT (player_id, model_id) DO NOTHING")).as("the listener's idempotent insert").isZero();
            }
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
                .schemas("fleet").defaultSchema("fleet")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=fleet", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
