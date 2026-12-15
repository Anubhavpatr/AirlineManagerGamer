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
 * Staff V3 on existing rows (round 13 brief U-e): migrate to V2, seed a workforce, migrate to V3, then check that the
 * workforce is untouched, that no player has a perk yet, and the constraints of {@code research_perk}. Plain JDBC.
 */
@Tag("integration")
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ResearchPerksMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();
    static final String INSERT = "INSERT INTO research_perk (player_id, hiring_discount_percent,"
            + " training_discount_percent, manager_cover_bonus, updated_at) VALUES ('%s', %d, %d, %d, now())";

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("2").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO workforce (player_id, hub_jobs, route_jobs, aircraft_jobs, permanent_workers,"
                    + " recruits, agency_wage, permanent_wage, hiring_cost, daily_payroll, updated_at) VALUES ('" + PLAYER
                    + "', 25, 6, 6, 10, 10, 120, 60, 300, 3840, now())");
        }
        flyway("3").migrate();
    }

    @Test
    @Order(1) // the other test inserts perks
    void existingWorkforcesAreUntouchedAndNobodyHasAPerk() throws SQLException {
        assertThat(one("SELECT daily_payroll FROM workforce WHERE player_id = '" + PLAYER + "'")).isEqualTo(3_840);
        assertThat(one("SELECT hiring_cost FROM workforce WHERE player_id = '" + PLAYER + "'")).isEqualTo(300);
        assertThat(one("SELECT count(*) FROM research_perk")).isZero();
    }

    @Test
    @Order(2)
    void onePerkRowPerPlayerWithValuesInRange() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            assertThat(s.executeUpdate(INSERT.formatted(PLAYER, 20, 25, 10))).isEqualTo(1);
            assertThat(s.executeUpdate(INSERT.formatted(PLAYER, 1, 1, 1) + " ON CONFLICT (player_id) DO NOTHING"))
                    .as("insert if absent").isZero();
            assertThat(fails(c, INSERT.formatted(PLAYER, 1, 1, 1))).as("primary key").isTrue();
            assertThat(fails(c, INSERT.formatted(UUID.randomUUID(), 100, 0, 0))).isTrue();
            assertThat(fails(c, INSERT.formatted(UUID.randomUUID(), 0, -1, 0))).isTrue();
            assertThat(fails(c, INSERT.formatted(UUID.randomUUID(), 0, 0, 1_001))).isTrue();
        }
        assertThat(one("SELECT hiring_discount_percent FROM research_perk WHERE player_id = '" + PLAYER + "'"))
                .isEqualTo(20);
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
