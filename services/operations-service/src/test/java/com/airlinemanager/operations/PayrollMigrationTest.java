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
 * V5 on existing rows (round 10 brief, B1): migrate to V4, seed a settled daily result with loan charges, migrate
 * to the latest version, then check that the old row reads as "no payroll" (its loan charges kept) and the
 * constraints of {@code payroll_rate}. Plain JDBC, as {@code ProgressionUpstreamMigrationTest}.
 */
@Tag("integration")
@Testcontainers
class PayrollMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    static final UUID RESULT = UUID.randomUUID();
    static final UUID PLAYER = UUID.randomUUID();

    @BeforeAll
    static void migrateSeedAndMigrate() throws SQLException {
        flyway("4").migrate();
        try (Connection c = connection(); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO operations.daily_result (result_id, player_id, game_day, revenue, costs, profit,"
                    + " carried_loss, loan_charges, status, computed_at, resolved_at) VALUES ('" + RESULT + "', '"
                    + PLAYER + "', '2026-12-14', 26000, 9200, 16800, 0, 1815, 'SETTLED', now(), now())");
        }
        flyway(null).migrate();
    }

    @Test
    void existingResultsHaveNoPayrollAndKeepTheirLoanCharges() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            try (ResultSet r = s.executeQuery("SELECT payroll, loan_charges FROM operations.daily_result"
                    + " WHERE result_id = '" + RESULT + "'")) {
                assertThat(r.next()).isTrue();
                assertThat(r.getLong(1)).isZero();
                assertThat(r.getLong(2)).isEqualTo(1815);
            }
            assertThat(ProgressionUpstreamMigrationTest.fails(c, "UPDATE operations.daily_result SET payroll = -1"))
                    .isTrue();
            assertThat(ProgressionUpstreamMigrationTest.fails(c, "UPDATE operations.daily_result SET payroll = 3840"))
                    .isFalse();
        }
    }

    @Test
    void thePayrollRateIsOneRowPerPlayerAndNeverNegative() throws SQLException {
        try (Connection c = connection(); var s = c.createStatement()) {
            String insert = "INSERT INTO operations.payroll_rate (player_id, daily_payroll, changed_at) VALUES ('"
                    + PLAYER + "', %d, now()) ON CONFLICT (player_id) DO NOTHING";
            assertThat(s.executeUpdate(insert.formatted(3_840))).isEqualTo(1);
            assertThat(s.executeUpdate(insert.formatted(1))).as("insert if absent").isZero();
            assertThat(ProgressionUpstreamMigrationTest.fails(c, "UPDATE operations.payroll_rate SET daily_payroll = -1"))
                    .isTrue();
            assertThat(ProgressionUpstreamMigrationTest.fails(c, "INSERT INTO operations.payroll_rate (player_id,"
                    + " daily_payroll) VALUES ('" + UUID.randomUUID() + "', 0)")).as("changed_at required").isTrue();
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
