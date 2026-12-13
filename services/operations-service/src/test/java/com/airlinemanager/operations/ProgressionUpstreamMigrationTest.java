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
 * V3 and V4 on existing rows (round 9 brief, B1 and B3): migrate to V2, seed a settled daily result and an open
 * flown-aircraft segment, migrate to the latest version, then check that the old rows read as "no loan charges"
 * and "no round trip", and the constraints of the new tables. Plain JDBC, as {@code StudyDiscountMigrationTest}.
 */
@Tag("integration")
@Testcontainers
class ProgressionUpstreamMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID RESULT = UUID.randomUUID();
    static final UUID SEGMENT = UUID.randomUUID();
    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("2").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO operations.daily_result (result_id, player_id, game_day, revenue, costs, profit,"
                    + " carried_loss, status, computed_at, resolved_at) VALUES ('" + RESULT + "', '" + PLAYER
                    + "', '2026-12-14', 26000, 9200, 16800, 0, 'SETTLED', now(), now())");
            s.executeUpdate("INSERT INTO operations.flown_aircraft (segment_id, aircraft_id, route_id, player_id,"
                    + " economy_seats, business_seats, first_seats, cabin_units, cruise_kmh, distance_km, departures,"
                    + " from_game) VALUES ('" + SEGMENT + "', '" + UUID.randomUUID() + "', '" + UUID.randomUUID()
                    + "', '" + PLAYER + "', 100, 0, 0, 100, 800, 1000, '{600}', now())");
        }
        flyway(null).migrate();
    }

    @Test
    void existingResultsHaveNoLoanChargesAndSegmentsNoRoundTrip() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT loan_charges FROM operations.daily_result WHERE result_id = '"
                    + RESULT + "'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getLong(1)).isZero();
            }
            try (ResultSet r = s.executeQuery("SELECT round_trip_minutes FROM operations.flown_aircraft"
                    + " WHERE segment_id = '" + SEGMENT + "'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getObject(1)).isNull();
            }
            assertThat(fails(c, "UPDATE operations.daily_result SET loan_charges = -1")).isTrue();
            assertThat(fails(c, "UPDATE operations.flown_aircraft SET round_trip_minutes = 0")).isTrue();
            assertThat(fails(c, "UPDATE operations.flown_aircraft SET round_trip_minutes = 480")).isFalse();
        }
    }

    @Test
    void theSpendingHistoryKeepsOneRowPerPlayerAndDayWithinTheRange() throws SQLException {
        try (Connection c = connection()) {
            String insert = "INSERT INTO operations.spending_level_history (player_id, effective_from_game_day, level,"
                    + " changed_at_game) VALUES ('" + PLAYER + "', '%s', %d, now())";
            assertThat(fails(c, insert.formatted("2026-12-15", -100))).isFalse();
            assertThat(fails(c, insert.formatted("2026-12-15", 50))).as("primary key").isTrue();
            assertThat(fails(c, insert.formatted("2026-12-16", 501))).isTrue();
            assertThat(fails(c, insert.formatted("2026-12-16", -501))).isTrue();
            assertThat(fails(c, insert.formatted("2026-12-16", 500))).isFalse();
        }
    }

    @Test
    void loanChargesAndAllocationsGuardTheirRows() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            UUID loan = UUID.randomUUID();
            String loanInsert = "INSERT INTO operations.loan_charge (loan_id, player_id, weekly_payment, status,"
                    + " changed_at) VALUES ('" + loan + "', '" + PLAYER + "', %d, '%s', now()) ON CONFLICT DO NOTHING";
            assertThat(s.executeUpdate(loanInsert.formatted(12_708, "ACTIVE"))).isEqualTo(1);
            assertThat(s.executeUpdate(loanInsert.formatted(1, "ACTIVE"))).as("insert if absent").isZero();
            assertThat(fails(c, "UPDATE operations.loan_charge SET status = 'PAID'")).isTrue();
            assertThat(fails(c, "UPDATE operations.loan_charge SET weekly_payment = -1")).isTrue();

            String raise = "INSERT INTO operations.characteristic_allocation (player_id, characteristic, total,"
                    + " allocated_at) VALUES ('" + PLAYER + "', 'COMFORT', %d, now()) ON CONFLICT (player_id,"
                    + " characteristic) DO UPDATE SET total = EXCLUDED.total, allocated_at = EXCLUDED.allocated_at"
                    + " WHERE characteristic_allocation.total < EXCLUDED.total";
            assertThat(s.executeUpdate(raise.formatted(40))).isEqualTo(1);
            assertThat(s.executeUpdate(raise.formatted(30))).as("a smaller total never wins").isZero();
            assertThat(s.executeUpdate(raise.formatted(50))).isEqualTo(1);
            try (ResultSet r = s.executeQuery("SELECT total FROM operations.characteristic_allocation")) {
                r.next();
                assertThat(r.getInt(1)).isEqualTo(50);
            }
            assertThat(fails(c, "INSERT INTO operations.characteristic_allocation (player_id, characteristic, total,"
                    + " allocated_at) VALUES ('" + PLAYER + "', 'SAFETY', 10, now())")).isTrue();
        }
    }

    static boolean fails(Connection c, String sql) {
        return StudyDiscountMigrationTest.fails(c, sql);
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
