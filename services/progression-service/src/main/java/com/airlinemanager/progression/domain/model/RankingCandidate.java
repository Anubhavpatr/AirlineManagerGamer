package com.airlinemanager.progression.domain.model;

import java.time.LocalDate;

/** A player who may enter the snapshot of a day: the average ending at that day, the current stars, the first day. */
public record RankingCandidate(PlayerId playerId, long sevenDayAverage, int stars, LocalDate firstDay) {
}
