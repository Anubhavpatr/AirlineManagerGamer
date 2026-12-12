package com.airlinemanager.fleet;

import com.airlinemanager.fleet.domain.model.RoundTrip;
import com.airlinemanager.fleet.domain.model.WeeklySchedule;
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
 * The V6 back-fill on 6a data (ADR 0021): migrate an empty schema to V4 (the last 6a migration, so
 * the test holds before and after round 6's V5 is merged), seed 6a aircraft, migrate to the latest
 * version, and compare each aircraft's departures with the domain's own
 * {@link WeeklySchedule#backToBack}({@link RoundTrip#of}). Plain JDBC: there is no application here,
 * only the schema.
 */
@Tag("integration")
@Testcontainers
class ScheduledDepartureMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    /** A seeded 6a aircraft and the route it flies (distance null: assigned, but the replica row is missing). */
    record Seed(UUID aircraftId, int cruiseKmh, Long distanceKm, Integer rotations, Long storedRoundTrip) {
    }

    static final List<Seed> SEEDS = new ArrayList<>();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("4").migrate();
        try (Connection c = connection()) {
            // Exact divisions, round-ups, a full week, a long haul and the shortest possible route.
            seedAssigned(c, 520, 350, null);    // KS-40 on 350 km: 202-minute blocks, 49 rotations max
            seedAssigned(c, 520, 344, 3);       // KS-40 on 344 km: 200 minutes
            seedAssigned(c, 860, 5479, null);   // long haul: 886 minutes, 11 rotations
            seedAssigned(c, 600, 600, null);    // exact division: 2 × (60 + 60) = 240 minutes, 42 rotations
            seedAssigned(c, 450, 1, 1);         // 1 km rounds up to one flight minute
            seedAssigned(c, 830, 9800, 1);
            seedWithoutReplica(c, 300, 7);
            seedUnassigned(c, "IN_SERVICE");
            seedUnassigned(c, "PENDING_PAYMENT");
        }
        flyway(null).migrate();
    }

    @Test
    void everyAssignedAircraftGetsItsRotationsBackToBackFromMondayMidnight() throws SQLException {
        try (Connection c = connection()) {
            for (Seed seed : SEEDS) {
                List<Integer> departures = departures(c, seed.aircraftId());
                if (seed.rotations() == null) {
                    assertThat(departures).as("unassigned %s", seed).isEmpty();
                    continue;
                }
                RoundTrip roundTrip = seed.distanceKm() == null ? new RoundTrip(seed.storedRoundTrip())
                        : RoundTrip.of(seed.distanceKm(), seed.cruiseKmh());
                assertThat(departures).as("departures of %s", seed)
                        .isEqualTo(WeeklySchedule.backToBack(roundTrip, seed.rotations()).departures());
                // weekly_rotations stays and equals the derived count.
                assertThat(departures).hasSize(rotationsColumn(c, seed.aircraftId()));
            }
        }
    }

    @Test
    void theSqlRoundTripIsTheDomainsForEveryDistance() throws SQLException {
        // The same expression as V6, evaluated for many distances and speeds against RoundTrip.of.
        try (Connection c = connection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT 2 * ((CAST(? AS BIGINT) * 60 + CAST(? AS INT) - 1) / CAST(? AS INT) + 60)")) {
            for (long distance : new long[]{0, 1, 59, 60, 344, 350, 1599, 1600, 5479, 9800, 14_999}) {
                for (int cruise : new int[]{450, 520, 600, 777, 830, 860, 910}) {
                    s.setLong(1, distance);
                    s.setInt(2, cruise);
                    s.setInt(3, cruise);
                    try (ResultSet r = s.executeQuery()) {
                        r.next();
                        assertThat(r.getLong(1)).as("%d km at %d km/h", distance, cruise)
                                .isEqualTo(RoundTrip.of(distance, cruise).minutes());
                    }
                }
            }
        }
    }

    @Test
    void theTableGuardsItsRows() throws SQLException {
        try (Connection c = connection()) {
            UUID assigned = SEEDS.get(0).aircraftId();
            assertThat(fails(c, "INSERT INTO fleet.scheduled_departure VALUES ('" + assigned + "', 0)"))
                    .as("primary key (aircraft_id, minute_of_week)").isTrue();
            assertThat(fails(c, "INSERT INTO fleet.scheduled_departure VALUES ('" + assigned + "', 10080)")).isTrue();
            assertThat(fails(c, "INSERT INTO fleet.scheduled_departure VALUES ('" + assigned + "', -1)")).isTrue();
            assertThat(fails(c, "INSERT INTO fleet.scheduled_departure VALUES ('" + UUID.randomUUID() + "', 5)"))
                    .as("foreign key to aircraft").isTrue();
        }
    }

    // --- seeding ---------------------------------------------------------------------------------

    static void seedAssigned(Connection c, int cruiseKmh, long distanceKm, Integer rotations) throws SQLException {
        RoundTrip roundTrip = RoundTrip.of(distanceKm, cruiseKmh);
        int n = rotations == null ? roundTrip.maxWeeklyRotations() : rotations;
        UUID route = UUID.randomUUID();
        try (PreparedStatement s = c.prepareStatement("INSERT INTO fleet.route_replica (route_id, player_id, from_iata,"
                + " to_iata, distance_km, status, from_runway_category, to_runway_category)"
                + " VALUES (?, ?, 'LHR', 'CDG', ?, 'ACTIVE', 10, 10)")) {
            s.setObject(1, route);
            s.setObject(2, UUID.randomUUID());
            s.setLong(3, distanceKm);
            s.executeUpdate();
        }
        UUID id = insertAircraft(c, "IN_SERVICE", cruiseKmh, route, n, roundTrip.minutes());
        SEEDS.add(new Seed(id, cruiseKmh, distanceKm, n, roundTrip.minutes()));
    }

    static void seedWithoutReplica(Connection c, long storedRoundTrip, int rotations) throws SQLException {
        UUID id = insertAircraft(c, "IN_SERVICE", 520, UUID.randomUUID(), rotations, storedRoundTrip);
        SEEDS.add(new Seed(id, 520, null, rotations, storedRoundTrip));
    }

    static void seedUnassigned(Connection c, String status) throws SQLException {
        UUID id = insertAircraft(c, status, 520, null, null, null);
        SEEDS.add(new Seed(id, 520, null, null, null));
    }

    static UUID insertAircraft(Connection c, String status, int cruiseKmh, UUID route, Integer rotations,
                               Long roundTrip) throws SQLException {
        UUID id = UUID.randomUUID();
        try (PreparedStatement s = c.prepareStatement("INSERT INTO fleet.aircraft (aircraft_id, player_id, model_id,"
                + " model_name, range_km, cruise_kmh, category, cabin_units, max_business, max_first, registration,"
                + " price, economy_seats, business_seats, first_seats, status, route_id, weekly_rotations,"
                + " round_trip_minutes, banked_flown_minutes, segment_started_at, age_started_at, ordered_at,"
                + " delivered_at) VALUES (?, ?, 'KS-40', 'Kestrel 40', 15000, ?, 3, 48, 8, 0, ?, 1200000, 30, 6, 0,"
                + " ?, ?, ?, ?, 0, ?, ?, ?, ?)")) {
            s.setObject(1, id);
            s.setObject(2, UUID.randomUUID());
            s.setInt(3, cruiseKmh);
            s.setString(4, "AM-" + id.toString().substring(0, 4).toUpperCase());
            s.setString(5, status);
            s.setObject(6, route);
            s.setObject(7, rotations);
            s.setObject(8, roundTrip);
            Timestamp t0 = Timestamp.from(T0);
            s.setTimestamp(9, t0);
            s.setTimestamp(10, t0);
            s.setTimestamp(11, t0);
            s.setTimestamp(12, "IN_SERVICE".equals(status) ? t0 : null);
            s.executeUpdate();
        }
        return id;
    }

    // --- helpers ---------------------------------------------------------------------------------

    static List<Integer> departures(Connection c, UUID aircraftId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT minute_of_week FROM fleet.scheduled_departure"
                + " WHERE aircraft_id = ? ORDER BY minute_of_week")) {
            s.setObject(1, aircraftId);
            List<Integer> minutes = new ArrayList<>();
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    minutes.add(r.getInt(1));
                }
            }
            return minutes;
        }
    }

    static int rotationsColumn(Connection c, UUID aircraftId) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("SELECT weekly_rotations FROM fleet.aircraft WHERE aircraft_id = ?")) {
            s.setObject(1, aircraftId);
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return r.getInt(1);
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
