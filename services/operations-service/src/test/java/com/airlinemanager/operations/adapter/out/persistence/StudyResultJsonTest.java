package com.airlinemanager.operations.adapter.out.persistence;

import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.StudyResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static com.airlinemanager.operations.domain.Fixtures.segment;
import static org.assertj.core.api.Assertions.assertThat;

/** The {@code market_study.result} column round-trips both result kinds through JSON. */
class StudyResultJsonTest {

    final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();

    @Test
    void simulationRoundTrips() throws Exception {
        StudyResult.Simulation simulation = new StudyResult.Simulation(ESTIMATOR.estimate(TERMS,
                new Fares(120, 338, 585), List.of(segment(TWICE_A_WEEK, Instant.parse("2026-01-01T00:00:00Z")))));

        String json = mapper.writeValueAsString(simulation);

        assertThat(mapper.readValue(json, StudyResult.Simulation.class)).isEqualTo(simulation);
    }

    @Test
    void auditRoundTrips() throws Exception {
        StudyResult.Audit audit = StudyResult.Audit.of(TERMS, DEMAND);
        assertThat(mapper.readValue(mapper.writeValueAsString(audit), StudyResult.Audit.class)).isEqualTo(audit);
    }
}
