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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V2 on seeded data (round 8, brief section C.2, ADR 0028): migrate to V1, seed an audit and a cancelled
 * simulation, migrate to the latest version, then check that existing studies keep their fee as base cost with no
 * discount, and the constraints of {@code player_study_discount} and the new columns. Plain JDBC.
 */
@Tag("integration")
@Testcontainers
class StudyDiscountMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID AUDIT = UUID.randomUUID();
    static final UUID SIMULATION = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("1").migrate();
        try (Connection c = connection()) {
            insertStudy(c, AUDIT, "AUDIT", null, 30_000, "PENDING_PAYMENT", null);
            insertStudy(c, SIMULATION, "SIMULATION", UUID.randomUUID(), 5_000, "CANCELLED", "operations.payment_timeout");
        }
        flyway(null).migrate();
    }

    @Test
    void existingStudiesKeepTheirFeeAsBaseCostWithoutDiscount() throws SQLException {
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT cost, base_cost, discount_percent FROM operations.market_study WHERE study_id = ?")) {
            for (Object[] row : new Object[][]{{AUDIT, 30_000L}, {SIMULATION, 5_000L}}) {
                s.setObject(1, row[0]);
                try (ResultSet r = s.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getLong(1)).isEqualTo(row[1]);
                    assertThat(r.getLong(2)).isEqualTo(row[1]);
                    assertThat(r.getInt(3)).isZero();
                }
            }
        }
    }

    @Test
    void theNewColumnsAndTheDiscountTableGuardTheirRows() throws SQLException {
        try (Connection c = connection()) {
            assertThat(fails(c, "UPDATE operations.market_study SET base_cost = cost - 1 WHERE study_id = '" + AUDIT + "'"))
                    .as("base_cost >= cost").isTrue();
            assertThat(fails(c, "UPDATE operations.market_study SET discount_percent = 101 WHERE study_id = '" + AUDIT
                    + "'")).isTrue();
            UUID player = UUID.randomUUID();
            String insert = "INSERT INTO operations.player_study_discount (player_id, audit_percent, simulation_percent,"
                    + " updated_at) VALUES ('" + player + "', %d, %d, now())";
            assertThat(fails(c, insert.formatted(10, 15))).isFalse();
            assertThat(fails(c, insert.formatted(10, 15))).as("primary key player_id").isTrue();
            assertThat(fails(c, "INSERT INTO operations.player_study_discount (player_id, audit_percent,"
                    + " simulation_percent, updated_at) VALUES ('" + UUID.randomUUID() + "', 0, 101, now())")).isTrue();
            try (var s = c.createStatement()) {
                assertThat(s.executeUpdate("INSERT INTO operations.player_study_discount (player_id, audit_percent,"
                        + " simulation_percent, updated_at) VALUES ('" + player + "', 0, 0, now())"
                        + " ON CONFLICT (player_id) DO NOTHING")).as("the listener's first insert").isZero();
                try (ResultSet r = s.executeQuery("SELECT audit_percent, simulation_percent,"
                        + " audit_completed_at FROM operations.player_study_discount WHERE player_id = '" + player + "'")) {
                    r.next();
                    assertThat(r.getInt(1)).isEqualTo(10);
                    assertThat(r.getInt(2)).isEqualTo(15);
                    assertThat(r.getTimestamp(3)).isNull();
                }
            }
        }
    }

    static void insertStudy(Connection c, UUID id, String kind, UUID route, long cost, String status,
                            String cancelReason) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("INSERT INTO operations.market_study (study_id, player_id, kind,"
                + " route_id, from_iata, to_iata, distance_km, from_size, to_size, economy_fare, business_fare,"
                + " first_fare, cost, debit_request_id, status, cancel_reason, requested_at, cancelled_at)"
                + " VALUES (?, ?, ?, ?, 'DXB', 'LHR', 5500, 10, 10, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            boolean simulation = route != null;
            Timestamp t = Timestamp.from(Instant.parse("2026-12-10T10:00:00Z"));
            s.setObject(1, id);
            s.setObject(2, UUID.randomUUID());
            s.setString(3, kind);
            s.setObject(4, route);
            s.setObject(5, simulation ? 120L : null);
            s.setObject(6, simulation ? 338L : null);
            s.setObject(7, simulation ? 585L : null);
            s.setLong(8, cost);
            s.setObject(9, UUID.randomUUID());
            s.setString(10, status);
            s.setString(11, cancelReason);
            s.setTimestamp(12, t);
            s.setTimestamp(13, cancelReason == null ? null : t);
            s.executeUpdate();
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
