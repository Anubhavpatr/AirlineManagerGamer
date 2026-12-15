package com.airlinemanager.research;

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
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V2 on an existing catalogue (round 11 brief, "Tests CI must run"): migrate to V1, seed a player with a DONE
 * and a running research, migrate to V2, then check that the 27 items were added, the 30 old
 * ones and the player's progress are untouched, and the widened CHECK constraints. Plain JDBC.
 */
@Tag("integration")
@Testcontainers
class ServicesTrackMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("1").migrate();
        try (Connection c = connection(); Statement s = c.createStatement()) {
            s.executeUpdate("INSERT INTO research.player_research (player_id, created_at) VALUES ('" + PLAYER + "', now())");
            s.executeUpdate("INSERT INTO research.research_progress (player_id, research_id, status, cost, request_id,"
                    + " requested_at, started_at, completes_at, completed_at) VALUES ('" + PLAYER + "', 'GEN-LAB-1',"
                    + " 'DONE', 500000, '" + UUID.randomUUID() + "', now(), now(), now(), now())");
            s.executeUpdate("INSERT INTO research.research_progress (player_id, research_id, status, cost, request_id,"
                    + " requested_at, started_at, completes_at) VALUES ('" + PLAYER + "', 'GEN-TEAM-1',"
                    + " 'IN_PROGRESS', 300000, '" + UUID.randomUUID() + "', now(), now(), now() + interval '5 minutes')");
        }
        flyway("2").migrate(); // V3 (round 13) has its own CargoTrackMigrationTest
    }

    @Test
    void itemsAreAddedAndProgressIsUntouched() throws SQLException {
        try (Connection c = connection(); Statement s = c.createStatement()) {
            assertThat(count(s, "SELECT count(*) FROM research.research_item")).isEqualTo(57);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE track = 'SERVICES' AND kind = 'SERVICE'"))
                    .isEqualTo(24);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE kind = 'FLEET' AND track = 'GENERAL'"))
                    .isEqualTo(3);
            assertThat(count(s, "SELECT count(*) FROM research.research_prerequisite WHERE research_id LIKE 'GEN-FLEET-%'"))
                    .isEqualTo(2);
            assertThat(count(s, "SELECT count(*) FROM research.research_progress WHERE player_id = '" + PLAYER + "'"))
                    .isEqualTo(2);
            try (ResultSet r = s.executeQuery("SELECT status FROM research.research_progress WHERE player_id = '"
                    + PLAYER + "' AND research_id = 'GEN-TEAM-1'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("IN_PROGRESS");
            }
            try (ResultSet r = s.executeQuery("SELECT effect_kind, effect_ref, effect_value, general_level, general_count"
                    + " FROM research.research_item WHERE research_id = 'SRV-SAFETY_AUDITS-BUDGET'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getString(1)).isEqualTo("SERVICE_UNLOCK");
                assertThat(r.getString(2)).isEqualTo("SAFETY_AUDITS:BUDGET");
                assertThat(r.getObject(3)).isNull();
                assertThat(r.getInt(4)).isEqualTo(2);
                assertThat(r.getInt(5)).isEqualTo(2);
            }
        }
    }

    @Test
    void theWidenedChecksStillRejectMismatches() throws SQLException {
        String insert = "INSERT INTO research.research_item (research_id, track, level, kind, name, cost,"
                + " duration_seconds, effect_kind, sort_order) VALUES ('X-%1$s', '%2$s', 1, '%3$s', 'x', 1, 1, 'X', %4$d)";
        try (Connection c = connection()) {
            assertThat(fails(c, insert.formatted("1", "SERVICES", "BANK", 9001))).as("services track, other kind").isTrue();
            assertThat(fails(c, insert.formatted("2", "GENERAL", "SERVICE", 9002))).as("service kind, general track").isTrue();
            assertThat(fails(c, insert.formatted("3", "AIRCRAFT", "FLEET", 9003))).as("fleet on aircraft").isTrue();
            assertThat(fails(c, insert.formatted("4", "CARGO", "CARGO", 9004))).as("unknown track").isTrue();
        }
    }

    static long count(Statement s, String sql) throws SQLException {
        try (ResultSet r = s.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        }
    }

    /** Runs {@code sql} in its own rolled-back transaction; {@code true} when the database refused it. */
    static boolean fails(Connection c, String sql) throws SQLException {
        c.setAutoCommit(false);
        try (Statement s = c.createStatement()) {
            s.executeUpdate(sql);
            return false;
        } catch (SQLException e) {
            return true;
        } finally {
            c.rollback();
            c.setAutoCommit(true);
        }
    }

    static Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("research").defaultSchema("research")
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl() + "&currentSchema=research", POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }
}
