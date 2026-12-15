package com.airlinemanager.fleet;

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
 * Fleet V8 on existing data (round 11, ADR 0039): migrate to V7, seed an aircraft and an unlock, migrate to the
 * latest version, then check that the existing rows are untouched and the constraints of {@code aircraft_order}
 * and {@code purchase_discount_cap}. Plain JDBC: only the schema.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AircraftOrderMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final UUID OWNED = UUID.randomUUID();
    static final UUID OWNER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("7").migrate();
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement("INSERT INTO fleet.aircraft (aircraft_id, player_id, model_id,"
                     + " model_name, range_km, cruise_kmh, category, cabin_units, max_business, max_first, registration,"
                     + " price, economy_seats, business_seats, first_seats, status, banked_flown_minutes,"
                     + " segment_started_at, age_started_at, ordered_at, delivered_at) VALUES (?, ?, 'KS-40',"
                     + " 'Kestrel 40', 1600, 520, 3, 48, 8, 0, 'AM-OWN8', 1200000, 30, 6, 0, 'IN_SERVICE', 0,"
                     + " ?, ?, ?, ?)")) {
            s.setObject(1, OWNED);
            s.setObject(2, OWNER);
            Timestamp t0 = Timestamp.from(T0);
            s.setTimestamp(3, t0);
            s.setTimestamp(4, t0);
            s.setTimestamp(5, t0);
            s.setTimestamp(6, t0);
            s.executeUpdate();
            c.createStatement().executeUpdate("INSERT INTO fleet.player_unlocked_model (player_id, model_id,"
                    + " research_id, unlocked_at) VALUES ('" + OWNER + "', 'MR-170', 'AIR-MR-170', now())");
        }
        flyway(null).migrate();
    }

    @Test
    @Order(1) // the other tests insert rows into the same database
    void existingRowsAreUntouchedAndTheNewTablesStartEmpty() throws SQLException {
        try (Connection c = connection()) {
            assertThat(count(c, "SELECT count(*) FROM fleet.aircraft WHERE aircraft_id = '" + OWNED
                    + "' AND status = 'IN_SERVICE' AND price = 1200000")).isEqualTo(1);
            assertThat(count(c, "SELECT count(*) FROM fleet.player_unlocked_model")).isEqualTo(1);
            assertThat(count(c, "SELECT count(*) FROM fleet.aircraft_order")).isZero();
            assertThat(count(c, "SELECT count(*) FROM fleet.purchase_discount_cap")).isZero();
            assertThat(count(c, "SELECT count(*) FROM fleet.flyway_schema_history WHERE version = '8' AND success"))
                    .isEqualTo(1);
        }
    }

    @Test
    void theOrderTableGuardsItsRows() throws SQLException {
        try (Connection c = connection()) {
            assertThat(fails(c, order("PAYMENT_PENDING", 3, 1_164_000, 3_492_000, 0, null, UUID.randomUUID())))
                    .as("a valid pending order").isFalse();
            assertThat(fails(c, order("PAYMENT_PENDING", 3, 1_164_000, 3_492_001, 0, null, UUID.randomUUID())))
                    .as("total = quantity × unit_price").isTrue();
            assertThat(fails(c, order("PAYMENT_PENDING", 0, 1_164_000, 0, 0, null, UUID.randomUUID())))
                    .as("quantity 1..10").isTrue();
            assertThat(fails(c, order("PAYMENT_PENDING", 11, 1_000, 11_000, 0, null, UUID.randomUUID())))
                    .as("quantity 1..10").isTrue();
            assertThat(fails(c, order("SHIPPED", 2, 1_000, 2_000, 0, "now()", UUID.randomUUID())))
                    .as("status list").isTrue();
            assertThat(fails(c, order("COMPLETED", 2, 1_000, 2_000, 1, "now()", UUID.randomUUID())))
                    .as("completed only with every aircraft").isTrue();
            assertThat(fails(c, order("COMPLETED", 2, 1_000, 2_000, 2, "now()", UUID.randomUUID()))).isFalse();
            assertThat(fails(c, order("REJECTED", 2, 1_000, 2_000, 1, "now()", UUID.randomUUID())))
                    .as("aircraft only for a paid order").isTrue();
            assertThat(fails(c, order("PAID", 2, 1_000, 2_000, 3, "now()", UUID.randomUUID())))
                    .as("created <= quantity").isTrue();
            assertThat(fails(c, order("PAID", 2, 1_000, 2_000, 0, null, UUID.randomUUID())))
                    .as("an answered order has resolved_at").isTrue();
            UUID request = UUID.randomUUID();
            assertThat(fails(c, order("PAID", 2, 1_000, 2_000, 0, "now()", request))).isFalse();
            assertThat(fails(c, order("PAID", 2, 1_000, 2_000, 0, "now()", request))).as("request_id unique").isTrue();
            assertThat(fails(c, "INSERT INTO fleet.aircraft_order (order_id, player_id, model_id, economy, business,"
                    + " first, quantity, unit_price, discount_bp, total, request_id, status, created, requested_at)"
                    + " VALUES (gen_random_uuid(), gen_random_uuid(), 'ZZ-999', 1, 0, 0, 1, 1, 0, 1,"
                    + " gen_random_uuid(), 'PAYMENT_PENDING', 0, now())")).as("foreign key to aircraft_model").isTrue();
        }
    }

    @Test
    void theCapTableTakesOneRowPerPlayerAndValidCaps() throws SQLException {
        try (Connection c = connection()) {
            UUID player = UUID.randomUUID();
            String insert = "INSERT INTO fleet.purchase_discount_cap (player_id, cap_bp, completed_at) VALUES ('"
                    + player + "', %d, NULL) ON CONFLICT (player_id) DO NOTHING";
            try (var s = c.createStatement()) {
                assertThat(s.executeUpdate(insert.formatted(600))).isEqualTo(1);
                assertThat(s.executeUpdate(insert.formatted(800))).as("the listener's idempotent insert").isZero();
            }
            assertThat(fails(c, "INSERT INTO fleet.purchase_discount_cap VALUES (gen_random_uuid(), 10001, now())"))
                    .isTrue();
            assertThat(fails(c, "INSERT INTO fleet.purchase_discount_cap VALUES (gen_random_uuid(), -1, now())"))
                    .isTrue();
        }
    }

    static String order(String status, int quantity, long unitPrice, long total, int created, String resolvedAt,
                        UUID requestId) {
        return "INSERT INTO fleet.aircraft_order (order_id, player_id, model_id, economy, business, first, quantity,"
                + " unit_price, discount_bp, total, request_id, status, created, requested_at, resolved_at) VALUES ("
                + "gen_random_uuid(), '" + OWNER + "', 'KS-40', 30, 6, 0, " + quantity + ", " + unitPrice + ", 300, "
                + total + ", '" + requestId + "', '" + status + "', " + created + ", now(), " + resolvedAt + ")";
    }

    static long count(Connection c, String sql) throws SQLException {
        try (ResultSet r = c.createStatement().executeQuery(sql)) {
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
