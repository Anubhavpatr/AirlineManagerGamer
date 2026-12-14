package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RankRecordedFact;
import com.airlinemanager.homeview.application.port.in.StarsChangedFact;
import com.airlinemanager.homeview.application.port.out.HomeStandingRepository;
import com.airlinemanager.homeview.application.service.GetHomeStandingService;
import com.airlinemanager.homeview.application.service.ProjectStandingService;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 9, ADR 0031: {@code progression.standing.events.v1} into the Home standing block, with fakes. */
class ProjectStandingServiceTest {

    static final LocalDate DAY = LocalDate.parse("2066-09-11");
    static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");

    static final class Rows implements HomeStandingRepository {
        final Map<PlayerId, HomeStanding> rows = new HashMap<>();
        final List<String> locks = new ArrayList<>();
        int saves;

        @Override
        public Optional<HomeStanding> findById(PlayerId playerId) {
            return Optional.ofNullable(rows.get(playerId)).map(Rows::copy);
        }

        @Override
        public void lockForProjection(PlayerId playerId) {
            locks.add(playerId.toString());
        }

        @Override
        public void save(HomeStanding s) {
            saves++;
            rows.put(s.playerId(), copy(s));
        }

        static HomeStanding copy(HomeStanding s) {
            return HomeStanding.restore(s.playerId(), s.stars(), s.tier(), s.sevenDayAverage(), s.gameDay().orElseThrow(),
                    s.starsEventAt().orElse(null), s.position().orElse(null), s.players().orElse(null),
                    s.rankGameDay().orElse(null), s.rankEventAt().orElse(null), s.positions());
        }
    }

    final Rows rows = new Rows();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectStandingService service = new ProjectStandingService(rows, inbox);
    final GetHomeStandingService query = new GetHomeStandingService(rows);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    StarsChangedFact stars(UUID id, LocalDate day, int stars, Instant at) {
        return new StarsChangedFact(id, at, player, day, stars, stars == 0 ? "NONE" : "REGIONAL", stars * 5_000L);
    }

    @Test
    void theBlockAppearsWithTheFirstEventAndRanksAddPositions() {
        assertThat(query.getStanding(player)).isEmpty();
        assertThat(service.starsChanged(stars(UUID.randomUUID(), DAY, 1, T0))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(service.rankRecorded(new RankRecordedFact(UUID.randomUUID(), T0, player, DAY, 3, 12, 5_000, 1,
                "REGIONAL"))).isEqualTo(ProjectionOutcome.APPLIED);
        HomeStanding s = query.getStanding(player).orElseThrow();
        assertThat(s.stars()).isEqualTo(1);
        assertThat(s.position()).contains(3);
        assertThat(s.players()).contains(12);
        assertThat(s.positions()).singleElement().satisfies(p -> assertThat(p.position()).isEqualTo(3));
        assertThat(rows.locks).containsExactly(player.toString(), player.toString());
    }

    @Test
    void duplicatesAndStaleEventsAreNotSaved() {
        UUID id = UUID.randomUUID();
        service.starsChanged(stars(id, DAY.plusDays(1), 2, T0));
        int saves = rows.saves;
        assertThat(service.starsChanged(stars(id, DAY.plusDays(1), 2, T0))).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(service.starsChanged(stars(UUID.randomUUID(), DAY, 5, T0.plusSeconds(9))))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(rows.saves).isEqualTo(saves);
        assertThat(rows.locks).hasSize(2);
    }
}
