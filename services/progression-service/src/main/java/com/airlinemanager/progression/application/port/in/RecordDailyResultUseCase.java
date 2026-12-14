package com.airlinemanager.progression.application.port.in;

/** Records a game day's structural profit in the player's standing. */
public interface RecordDailyResultUseCase {

    enum Outcome { RECORDED, REPLACED, DUPLICATE_DAY, TOO_OLD, DUPLICATE_EVENT }

    Outcome dailyResult(DailyResultFact fact);
}
