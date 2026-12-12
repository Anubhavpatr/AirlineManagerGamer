package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.ItemStatus;
import com.airlinemanager.research.domain.model.ResearchItem;

import java.time.Duration;
import java.time.Instant;

/**
 * One item of the tree for one player. {@code duration} is the effective (scaled) duration;
 * {@code startedAt} / {@code completesAt} are set while running and once done.
 */
public record ItemView(ResearchItem item, ItemStatus status, Duration duration, Instant startedAt,
                       Instant completesAt) {
}
