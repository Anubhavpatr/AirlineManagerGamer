package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.WalletAnswerCommand;
import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoDayStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Applies the wallet's answer to the cargo day that asked. One lock: the {@code cargo_day} row
 * ({@code PESSIMISTIC_WRITE}). Answers to other askers' requests are ignored.
 */
public class HandleWalletAnswerService implements HandleWalletAnswerUseCase {

    private final CargoDayRepository days;
    private final ProcessedEvents processedEvents;

    public HandleWalletAnswerService(CargoDayRepository days, ProcessedEvents processedEvents) {
        this.days = days;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome handle(WalletAnswerCommand command) {
        if (!processedEvents.markProcessed(command.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Optional<CargoDay> found = days.findByRequestIdForUpdate(command.requestId())
                .filter(d -> d.playerId().equals(command.playerId()));
        if (found.isEmpty()) {
            return Outcome.UNKNOWN_REQUEST;
        }
        CargoDay day = found.get();
        if (!day.applyAnswer(command.kind())) {
            return Outcome.NO_CHANGE;
        }
        days.save(day);
        return day.status() == CargoDayStatus.UNPAID ? Outcome.UNPAID : Outcome.SETTLED;
    }
}
