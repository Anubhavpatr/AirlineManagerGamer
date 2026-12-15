package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.cargo.domain.event.CargoLossRequested;
import com.airlinemanager.cargo.domain.event.CargoRevenueRequested;
import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A player's cargo result of one complete game day and its one wallet request (ADR 0044). A positive net is credited
 * ({@code cargo.revenue}), a negative one debited ({@code cargo.loss}), zero is settled at once. A refused loss stays
 * {@code UNPAID}: no retry, nothing carried (ours).
 */
public final class CargoDay extends AggregateRoot<UUID> {

    public static final String INVALID = "cargo.invalid_day";

    private final PlayerId playerId;
    private final LocalDate gameDay;
    private final long tonnes;
    private final long revenue;
    private final long flightCosts;
    private final long serviceCost;
    private final UUID requestId;
    private CargoDayStatus status;

    private CargoDay(PlayerId playerId, LocalDate gameDay, long tonnes, long revenue, long flightCosts,
                     long serviceCost, UUID requestId, CargoDayStatus status) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.gameDay = Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        Preconditions.require(tonnes >= 0 && revenue >= 0 && flightCosts >= 0 && serviceCost >= 0, INVALID,
                "A day's amounts must not be negative");
        this.tonnes = tonnes;
        this.revenue = revenue;
        this.flightCosts = flightCosts;
        this.serviceCost = serviceCost;
        this.requestId = Preconditions.requireNonNull(requestId, INVALID, "requestId is required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
    }

    /** Adds up the day's routes and, unless the net is zero, asks the wallet for it. */
    public static CargoDay settle(PlayerId playerId, LocalDate gameDay, List<CargoRouteLine> lines, Instant now) {
        long tonnes = 0;
        long revenue = 0;
        long flightCosts = 0;
        long serviceCost = 0;
        for (CargoRouteLine line : lines) {
            tonnes += line.tonnes();
            revenue += line.revenue();
            flightCosts += line.flightCosts();
            serviceCost += line.serviceCost();
        }
        CargoDay day = new CargoDay(playerId, gameDay, tonnes, revenue, flightCosts, serviceCost,
                CargoRequestIds.day(playerId, gameDay), CargoDayStatus.PENDING);
        long net = day.net();
        if (net > 0) {
            day.registerEvent(new CargoRevenueRequested(UUID.randomUUID(), now, playerId, day.requestId, gameDay, net));
        } else if (net < 0) {
            day.registerEvent(new CargoLossRequested(UUID.randomUUID(), now, playerId, day.requestId, gameDay, -net));
        } else {
            day.status = CargoDayStatus.SETTLED;
        }
        return day;
    }

    /** Rehydrates from persistence. Records no events. */
    public static CargoDay restore(PlayerId playerId, LocalDate gameDay, long tonnes, long revenue, long flightCosts,
                                   long serviceCost, UUID requestId, CargoDayStatus status) {
        return new CargoDay(playerId, gameDay, tonnes, revenue, flightCosts, serviceCost, requestId, status);
    }

    /**
     * The wallet's answer. Repeats, and an answer that does not fit the request (a credit for a loss), change nothing.
     *
     * @return {@code true} if the status changed
     */
    public boolean applyAnswer(WalletAnswer answer) {
        Preconditions.requireNonNull(answer, INVALID, "answer is required");
        if (status != CargoDayStatus.PENDING || (answer == WalletAnswer.CREDITED) != (net() > 0)) {
            return false;
        }
        status = answer == WalletAnswer.DEBIT_REJECTED ? CargoDayStatus.UNPAID : CargoDayStatus.SETTLED;
        return true;
    }

    public long net() {
        return revenue - flightCosts - serviceCost;
    }

    /** The request id also names the day: it is derived from the player and the game day. */
    @Override
    public UUID id() { return requestId; }
    public PlayerId playerId() { return playerId; }
    public LocalDate gameDay() { return gameDay; }
    public long tonnes() { return tonnes; }
    public long revenue() { return revenue; }
    public long flightCosts() { return flightCosts; }
    public long serviceCost() { return serviceCost; }
    public UUID requestId() { return requestId; }
    public CargoDayStatus status() { return status; }
}
