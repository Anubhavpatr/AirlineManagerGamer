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
 * V3 on an existing catalogue (round 13 brief, "Tests CI must run"): migrate to V2, seed a player with a DONE and a
 * running research, migrate to the latest version, then check that the 12 items were added with their prerequisites
 * and effects, the 57 old ones and the player's progress are untouched, and the new CHECK constraints. Plain JDBC.
 */
@Tag("integration")
@Testcontainers
class CargoTrackMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("2").migrate();
        try (Connection c = connection(); Statement s = c.createStatement()) {
            s.executeUpdate("INSERT INTO research.player_research (player_id, created_at) VALUES ('" + PLAYER + "', now())");
            s.executeUpdate("INSERT INTO research.research_progress (player_id, research_id, status, cost, request_id,"
                    + " requested_at, started_at, completes_at, completed_at) VALUES ('" + PLAYER + "', 'GEN-LAB-1',"
                    + " 'DONE', 500000, '" + UUID.randomUUID() + "', now(), now(), now(), now())");
            s.executeUpdate("INSERT INTO research.research_progress (player_id, research_id, status, cost, request_id,"
                    + " requested_at, started_at, completes_at) VALUES ('" + PLAYER + "', 'GEN-TEAM-1',"
                    + " 'IN_PROGRESS', 300000, '" + UUID.randomUUID() + "', now(), now(), now() + interval '5 minutes')");
        }
        flyway(null).migrate();
    }

    @Test
    void itemsAreAddedAndProgressIsUntouched() throws SQLException {
        try (Connection c = connection(); Statement s = c.createStatement()) {
            assertThat(count(s, "SELECT count(*) FROM research.research_item")).isEqualTo(69);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE track = 'CARGO' AND level = 1"))
                    .isEqualTo(9);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE kind = 'STAFF' AND track = 'GENERAL'"))
                    .isEqualTo(3);
            assertThat(count(s, "SELECT count(*) FROM research.research_prerequisite WHERE prerequisite_id = 'GEN-CARGO-1'"
                    + " AND research_id LIKE 'CRG-%'")).isEqualTo(9);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE second_effect_ref IS NOT NULL"))
                    .isEqualTo(6);
            assertThat(count(s, "SELECT count(*) FROM research.research_item WHERE research_id ="
                    + " 'CRG-SVC-NIGHT_FREIGHTER_SLOTS' AND effect_ref = 'NIGHT_FREIGHTER_SLOTS:BUDGET'"
                    + " AND second_effect_ref = 'NIGHT_FREIGHTER_SLOTS:PREMIUM'")).isEqualTo(1);
            assertThat(count(s, "SELECT count(*) FROM research.research_progress WHERE player_id = '" + PLAYER
                    + "' AND (research_id, status) IN (('GEN-LAB-1', 'DONE'), ('GEN-TEAM-1', 'IN_PROGRESS'))"))
                    .isEqualTo(2);
        }
    }

    @Test
    void theNewChecksStillRejectMismatches() throws SQLException {
        String insert = "INSERT INTO research.research_item (research_id, track, level, kind, name, cost,"
                + " duration_seconds, effect_kind, sort_order) VALUES ('X-%1$s', '%2$s', 1, '%3$s', 'x', 1, 1, 'X', %4$d)";
        try (Connection c = connection()) {
            assertThat(fails(c, insert.formatted("1", "CARGO", "AIRCRAFT", 9001))).as("freighter item").isFalse();
            assertThat(fails(c, insert.formatted("2", "CARGO", "SERVICE", 9002))).as("cargo service item").isFalse();
            assertThat(fails(c, insert.formatted("3", "CARGO", "CARGO", 9003))).as("cargo track, other kind").isTrue();
            assertThat(fails(c, insert.formatted("4", "AIRCRAFT", "SERVICE", 9004))).as("service on aircraft").isTrue();
            assertThat(fails(c, insert.formatted("5", "SERVICES", "STAFF", 9005))).as("staff on services").isTrue();
            assertThat(fails(c, insert.formatted("6", "GENERAL", "AIRCRAFT", 9006))).as("aircraft on general").isTrue();
            assertThat(fails(c, insert.formatted("7", "MOON", "BANK", 9007))).as("unknown track").isTrue();
            assertThat(fails(c, "UPDATE research.research_item SET second_effect_ref = 'X' WHERE research_id = 'GEN-LAB-1'"))
                    .as("a second ref without a first").isTrue();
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
