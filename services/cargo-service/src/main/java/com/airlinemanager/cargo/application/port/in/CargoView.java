package com.airlinemanager.cargo.application.port.in;

import java.time.LocalDate;
import java.util.List;

/**
 * A player's cargo today.
 *
 * @param gameDay {@code null} until the game clock has started
 */
public record CargoView(boolean unlocked, LocalDate gameDay, int transit, int coverage, int passengerDemandPenaltyBp,
                        List<CargoRouteView> routes) {
}
