package com.airlinemanager.banking.application.port.in;

/**
 * First mini transaction of the results listener (brief M-b): the inbox and the {@code structural_profit_day}
 * insert-if-absent. One thing only (R4); the judging is {@link JudgeForecastsUseCase}, in its own transaction.
 */
public interface RecordStructuralProfitUseCase {

    Outcome record(StructuralProfitFact fact);

    enum Outcome { RECORDED, ALREADY_KNOWN, NO_PROFIT, DUPLICATE }
}
