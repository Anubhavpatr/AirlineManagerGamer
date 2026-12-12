package com.airlinemanager.network;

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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code V7__route_market_sizes.sql} on round 6 data (ADR 0023): migrate an empty schema to V6, seed
 * routes in every status, migrate to the latest version, and check that the old routes keep their
 * data with unknown sizes (no backfill), that a new route can store sizes, and that the checks hold.
 * Plain JDBC: only the schema is under test.
 */
@Tag("integration")
@Testcontainers
class RouteMarketSizesMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    static final List<UUID> SEEDED = new ArrayList<>();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("6").migrate();
        try (Connection c = connection()) {
            for (String status : new String[]{"PENDING_PAYMENT", "ACTIVE", "CLOSED", "CANCELLED"}) {
                SEEDED.add(insertRoute(c, status, "DXB", "LHR"));
            }
        }
        flyway(null).migrate();
    }

    @Test
    void routesFromBeforeRound7KeepTheirDataAndHaveNoSizes() throws SQLException {
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement("SELECT status, opening_cost, from_market_size, to_market_size"
                     + " FROM network.route WHERE route_id = ?")) {
            for (UUID id : SEEDED) {
                s.setObject(1, id);
                try (ResultSet r = s.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getLong("opening_cost")).isEqualTo(179_370);
                    assertThat(r.getObject("from_market_size")).as("from size of %s", r.getString("status")).isNull();
                    assertThat(r.getObject("to_market_size")).isNull();
                }
            }
        }
    }

    @Test
    void newRoutesStoreSizesOneToTenOrNone() throws SQLException {
        try (Connection c = connection()) {
            UUID route = insertRoute(c, "PENDING_PAYMENT", "DXB", "JFK");
            assertThat(fails(c, "UPDATE network.route SET from_market_size = 10, to_market_size = 1"
                    + " WHERE route_id = '" + route + "'")).isFalse();
            assertThat(fails(c, "UPDATE network.route SET from_market_size = NULL, to_market_size = 7"
                    + " WHERE route_id = '" + route + "'")).isFalse();
            assertThat(fails(c, "UPDATE network.route SET from_market_size = 0 WHERE route_id = '" + route + "'"))
                    .isTrue();
            assertThat(fails(c, "UPDATE network.route SET to_market_size = 11 WHERE route_id = '" + route + "'"))
                    .isTrue();
        }
    }

    // --- helpers ---------------------------------------------------------------------------------

    static UUID insertRoute(Connection c, String status, String from, String to) throws SQLException {
        UUID id = UUID.randomUUID();
        Timestamp t0 = Timestamp.from(T0);
        try (PreparedStatement s = c.prepareStatement("INSERT INTO network.route (route_id, player_id, origin_iata,"
                + " origin_lat, origin_lon, destination_iata, destination_lat, destination_lon, pair_first, pair_second,"
                + " distance_km, opening_cost, gross_cost, discount_percent, debit_request_id, status, cancel_reason,"
                + " requested_at, opened_at, cancelled_at, closed_at)"
                + " VALUES (?, ?, ?, 25.25, 55.36, ?, 51.47, -0.45, ?, ?, 5497, 179370, 599700, 70, ?, ?, ?, ?, ?, ?, ?)")) {
            s.setObject(1, id);
            s.setObject(2, UUID.randomUUID());
            s.setString(3, from);
            s.setString(4, to);
            s.setString(5, from.compareTo(to) < 0 ? from : to);
            s.setString(6, from.compareTo(to) < 0 ? to : from);
            s.setObject(7, UUID.randomUUID());
            s.setString(8, status);
            s.setString(9, "CANCELLED".equals(status) ? "wallet.insufficient_funds" : null);
            s.setTimestamp(10, t0);
            s.setTimestamp(11, "ACTIVE".equals(status) || "CLOSED".equals(status) ? t0 : null);
            s.setTimestamp(12, "CANCELLED".equals(status) ? t0 : null);
            s.setTimestamp(13, "CLOSED".equals(status) ? t0 : null);
            s.executeUpdate();
        }
        return id;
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
                .schemas("network").defaultSchema("network")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=network", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
