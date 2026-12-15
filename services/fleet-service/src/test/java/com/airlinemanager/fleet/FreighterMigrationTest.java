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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V9 on existing rows (round 13 brief U-c, ADR 0045): migrate to V8, insert a passenger aircraft, migrate to V9, then
 * check that it keeps {@code cargo_tonnes} 0, the three freighter models, and the CHECKs on both tables.
 * Plain JDBC: there is no application here, only the schema.
 */
@Tag("integration")
@Testcontainers
class FreighterMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID OWNED = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("8").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate(aircraft(OWNED, "KS-40", "AM-OWN1", 48, 30, null));
        }
        flyway("9").migrate();
    }

    @Test
    void existingAircraftAndModelsStayPassenger() throws SQLException {
        assertThat(rows("SELECT cabin_units, cargo_tonnes, economy_seats FROM fleet.aircraft WHERE aircraft_id = '"
                + OWNED + "'")).containsExactly("48|0|30");
        assertThat(rows("SELECT count(*) FROM fleet.aircraft_model WHERE cargo_tonnes = 0 AND cabin_units > 0"))
                .containsExactly("12");
    }

    @Test
    void theThreeFreightersAreTheBriefs() throws SQLException {
        assertThat(rows("SELECT model_id, name, maker, range_km, cruise_kmh, category, cabin_units, max_business,"
                + " max_first, cargo_tonnes, price, check_a_cost, check_d_cost, unlock_research_id"
                + " FROM fleet.aircraft_model WHERE cargo_tonnes > 0 ORDER BY cargo_tonnes")).containsExactly(
                "KF-20|Kestrel 20F|Kestrel Aerospace|2200|560|3|0|0|0|20|1500000|22000|150000|CRG-KF-20",
                "AF-60|Aerolis Hauler 60|Aerolis|5200|800|6|0|0|0|60|4800000|70000|480000|CRG-AF-60",
                "AF-120|Aerolis Hauler 120|Aerolis|8500|850|8|0|0|0|120|11000000|160000|1100000|CRG-AF-120");
    }

    @Test
    void anAircraftHasACabinOrCarriesCargo() throws SQLException {
        try (Connection c = connection()) {
            assertThat(fails(c, aircraft(UUID.randomUUID(), "AF-60", "AM-FRT1", 0, 0, 60))).as("a freighter").isFalse();
            assertThat(fails(c, aircraft(UUID.randomUUID(), "AF-60", "AM-FRT2", 0, 0, 0))).as("neither").isTrue();
            assertThat(fails(c, aircraft(UUID.randomUUID(), "AF-60", "AM-FRT3", 48, 0, 60))).as("both").isTrue();
            assertThat(fails(c, aircraft(UUID.randomUUID(), "AF-60", "AM-FRT4", 0, 1, 60))).as("a seat").isTrue();
            assertThat(fails(c, aircraft(UUID.randomUUID(), "AF-60", "AM-FRT5", 48, 0, -1))).as("negative").isTrue();
            assertThat(fails(c, "UPDATE fleet.aircraft_model SET cabin_units = 10 WHERE model_id = 'KF-20'")).isTrue();
            assertThat(fails(c, "UPDATE fleet.aircraft_model SET cabin_units = 0 WHERE model_id = 'KS-40'")).isTrue();
        }
    }

    /** An insert of an aircraft in service; {@code cargoTonnes} null leaves the column out (before V9). */
    static String aircraft(UUID id, String model, String registration, int cabinUnits, int economy,
                           Integer cargoTonnes) {
        return "INSERT INTO fleet.aircraft (aircraft_id, player_id, model_id, model_name, range_km, cruise_kmh,"
                + " category, cabin_units, max_business, max_first, registration, price, economy_seats, business_seats,"
                + " first_seats, status, banked_flown_minutes, segment_started_at, age_started_at, ordered_at,"
                + " delivered_at" + (cargoTonnes == null ? "" : ", cargo_tonnes") + ") VALUES ('" + id + "', '"
                + UUID.randomUUID() + "', '" + model + "', 'A model', 1600, 520, 3, " + cabinUnits + ", 8, 0, '"
                + registration + "', 1200000, " + economy + ", 0, 0, 'IN_SERVICE', 0, now(), now(), now(), now()"
                + (cargoTonnes == null ? "" : ", " + cargoTonnes) + ")";
    }

    static List<String> rows(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection c = connection(); ResultSet r = c.createStatement().executeQuery(sql)) {
            int columns = r.getMetaData().getColumnCount();
            while (r.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= columns; i++) {
                    row.add(r.getString(i));
                }
                rows.add(String.join("|", row));
            }
        }
        return rows;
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
