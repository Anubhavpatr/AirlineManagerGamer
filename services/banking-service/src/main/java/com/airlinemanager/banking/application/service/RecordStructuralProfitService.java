package com.airlinemanager.banking.application.service;

import com.airlinemanager.banking.application.port.in.RecordStructuralProfitUseCase;
import com.airlinemanager.banking.application.port.in.StructuralProfitFact;
import com.airlinemanager.banking.application.port.out.ProcessedEvents;
import com.airlinemanager.banking.application.port.out.StructuralProfits;
import org.springframework.transaction.annotation.Transactional;

/**
 * The results listener's first mini transaction (brief M-b): the inbox, then {@code structural_profit_day}
 * insert-if-absent ({@code ON CONFLICT DO NOTHING}: a day's first result is kept). No lock beyond the PK.
 */
public class RecordStructuralProfitService implements RecordStructuralProfitUseCase {

    private final StructuralProfits profits;
    private final ProcessedEvents processedEvents;

    public RecordStructuralProfitService(StructuralProfits profits, ProcessedEvents processedEvents) {
        this.profits = profits;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome record(StructuralProfitFact fact) {
        if (!processedEvents.markProcessed(fact.eventId())) {
            return Outcome.DUPLICATE;
        }
        if (fact.structuralProfit() == null) {
            return Outcome.NO_PROFIT;
        }
        return profits.insertIfAbsent(fact.playerId(), fact.gameDay(), fact.structuralProfit())
                ? Outcome.RECORDED : Outcome.ALREADY_KNOWN;
    }
}
