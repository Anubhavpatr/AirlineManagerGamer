package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.GetForecastQuery;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.domain.forecast.ForecastDay;
import com.airlinemanager.operations.domain.forecast.StructuralForecast;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.LoanCharge;
import com.airlinemanager.operations.domain.model.PayrollRate;
import com.airlinemanager.operations.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The structural forecast (brief M-c, ADR 0042): plain reads in one read-only transaction, no lock, no write.
 * {@code ESTIMATE}: the settlement's own path ({@link DayCharacteristics#of} for the day's segments, markets, fares
 * and characteristics, services and training in force that day as far as known today, then
 * {@link DaySettlement#linesFor} with the day's effects, i.e. the route-day rule), with today's {@code loan_charge}
 * and {@code payroll_rate} replicas. {@code ACTUAL} (yesterday only): the stored daily result.
 */
public class GetForecastService implements GetForecastQuery {

    private final DayCharacteristics dayCharacteristics;
    private final DaySettlement daySettlement;
    private final DailyResultRepository results;
    private final LoanChargeReplica loans;
    private final PayrollRateReplica payroll;
    private final GameClockRepository clocks;
    private final Clock clock;

    public GetForecastService(DayCharacteristics dayCharacteristics, DaySettlement daySettlement,
                              DailyResultRepository results, LoanChargeReplica loans, PayrollRateReplica payroll,
                              GameClockRepository clocks, Clock clock) {
        this.dayCharacteristics = dayCharacteristics;
        this.daySettlement = daySettlement;
        this.results = results;
        this.loans = loans;
        this.payroll = payroll;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public StructuralForecast forecast(PlayerId playerId) {
        GameClock gameClock = clocks.current();
        if (!gameClock.isStarted()) {
            return StructuralForecast.none();
        }
        LocalDate today = GameCalendar.dayOf(gameClock.gameTimeAt(clock.instant()));
        LocalDate yesterday = today.minusDays(1);
        long loanCharges = LoanCharge.dailyCharges(loans.findByPlayer(playerId));
        long dayPayroll = PayrollRate.dailyPayroll(payroll.find(playerId));
        Optional<DailyResult> settledYesterday = results.findLatest(playerId, 2).stream()
                .filter(r -> r.gameDay().equals(yesterday)).findFirst();
        List<ForecastDay> days = new ArrayList<>(StructuralForecast.DAY_OFFSETS.size());
        for (LocalDate day : StructuralForecast.daysOf(today)) {
            if (day.equals(yesterday) && settledYesterday.isPresent()) {
                days.add(ForecastDay.actual(settledYesterday.get()));
            } else {
                days.add(estimate(playerId, day, loanCharges, dayPayroll));
            }
        }
        return new StructuralForecast(today, days);
    }

    private ForecastDay estimate(PlayerId playerId, LocalDate day, long loanCharges, long dayPayroll) {
        DayCharacteristics.Day d = dayCharacteristics.of(playerId, day);
        DaySettlement.Lines lines = daySettlement.linesFor(day, d.segments(), d.markets(), d.effects());
        return ForecastDay.estimate(day, lines.lines(), loanCharges, dayPayroll);
    }
}
