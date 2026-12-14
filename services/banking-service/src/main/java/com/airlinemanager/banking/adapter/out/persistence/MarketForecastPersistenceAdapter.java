package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.MarketForecasts;
import com.airlinemanager.banking.domain.model.LoanId;
import com.airlinemanager.banking.domain.model.MarketForecast;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The judgement side of {@code market_forecast} (ADR 0042). Lock site (ADR 0019): {@code findDueUnjudgedForUpdate}
 * ({@code PESSIMISTIC_WRITE}, after the {@code credit_rating} row); backstop: {@code saveJudgement}'s
 * {@code WHERE judged_at IS NULL}.
 */
@Repository
class MarketForecastPersistenceAdapter implements MarketForecasts {

    private final MarketForecastSpringDataRepository repository;

    MarketForecastPersistenceAdapter(MarketForecastSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<MarketForecast> findPending(PlayerId playerId) {
        return repository.findFirstByPlayerIdAndJudgedAtIsNull(playerId.value())
                .map(MarketForecastPersistenceAdapter::toDomain);
    }

    @Override
    public List<MarketForecast> findDueUnjudgedForUpdate(PlayerId playerId, LocalDate gameDay) {
        return repository.findDueUnjudgedForUpdate(playerId.value(), gameDay).stream()
                .map(MarketForecastPersistenceAdapter::toDomain).toList();
    }

    @Override
    public boolean saveJudgement(MarketForecast f) {
        return repository.saveJudgement(f.loanId().value(), f.actual().orElse(null),
                f.scoreChange().orElseThrow(), f.judgedAt().orElseThrow()) == 1;
    }

    @Override
    public List<MarketForecast> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerId(playerId.value()).stream()
                .map(MarketForecastPersistenceAdapter::toDomain).toList();
    }

    static MarketForecast toDomain(MarketForecastJpaEntity e) {
        return MarketForecast.restore(new LoanId(e.getId()), new PlayerId(e.getPlayerId()), e.getForecastGameDay(),
                e.getForecast(), e.getActual(), e.getScoreChange(), e.getJudgedAt());
    }
}
