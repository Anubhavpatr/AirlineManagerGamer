package com.airlinemanager.fleet.domain;

import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Test data shared by domain and application tests. */
public final class Fixtures {

    public static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");
    public static final PlayerId PLAYER = new PlayerId(UUID.fromString("11111111-1111-1111-1111-111111111111"));
    public static final PlayerId OTHER_PLAYER = new PlayerId(UUID.fromString("22222222-2222-2222-2222-222222222222"));

    /** Started at T0, one real second = one game minute (speed 60). */
    public static final GameClock CLOCK = new GameClock(Instant.parse("2066-01-01T00:00:00Z"), T0, 60, T0);

    /** Short-haul: 1,600 km, 520 km/h, category 3, 48 units (max 8 J, 0 F). */
    public static final AircraftModel SMALL = new AircraftModel(new AircraftModelId("KS-40"), "Kestrel 40",
            "Kestrel Aerospace", 1600, 520, new RunwayCategory(3), 48, 8, 0, Money.cash(1_200_000),
            Money.cash(18_000), Money.cash(120_000));

    /** Long-haul: 9,800 km, 860 km/h, category 8, 280 units (max 48 J, 20 F). */
    public static final AircraftModel LONG = new AircraftModel(new AircraftModelId("NS-260"), "Norrsky Fjord 260",
            "Norrsky Aviation", 9800, 860, new RunwayCategory(8), 280, 48, 20, Money.cash(9_500_000),
            Money.cash(142_000), Money.cash(950_000));

    /** Round 13: the 60 t freighter, 5,200 km, 800 km/h, category 6, no cabin, unlocked by CRG-AF-60. */
    public static final AircraftModel FREIGHTER = new AircraftModel(new AircraftModelId("AF-60"), "Aerolis Hauler 60",
            "Aerolis", 5200, 800, new RunwayCategory(6), 0, 0, 0, Money.cash(4_800_000), Money.cash(70_000),
            Money.cash(480_000), "CRG-AF-60", 60);

    /** The only layout a freighter accepts. */
    public static final CabinLayout NO_SEATS = new CabinLayout(0, 0, 0);

    private Fixtures() {
    }

    public static OwnedRoute route(long distanceKm, int fromCategory, int toCategory) {
        return route(PLAYER, distanceKm, fromCategory, toCategory);
    }

    public static OwnedRoute route(PlayerId player, long distanceKm, int fromCategory, int toCategory) {
        return OwnedRoute.opened(new RouteId(UUID.randomUUID()), player, new Iata("LHR"), new Iata("CDG"), distanceKm)
                .withCategories(new RunwayCategory(fromCategory), new RunwayCategory(toCategory));
    }

    /** A freshly ordered aircraft, events already pulled. */
    public static Aircraft ordered(AircraftModel model, RequestId purchase) {
        Aircraft aircraft = Aircraft.order(AircraftId.newId(), PLAYER, model, new CabinLayout(30, 6, 0),
                new Registration("AM-7Q3K"), purchase, T0);
        aircraft.pullDomainEvents();
        return aircraft;
    }

    /** Delivery times of zero: paid and delivered at the same instant. */
    public static final DeliveryTimes INSTANT_DELIVERY = new DeliveryTimes(Duration.ZERO, Duration.ZERO, Duration.ZERO);

    /** A paid aircraft in delivery until {@code T0 + 10 min} (the default for SMALL), events already pulled. */
    public static Aircraft inDelivery(AircraftModel model) {
        RequestId purchase = RequestId.newId();
        Aircraft aircraft = ordered(model, purchase);
        aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0);
        aircraft.pullDomainEvents();
        return aircraft;
    }

    /** An aircraft paid and delivered at T0, events already pulled. */
    public static Aircraft delivered(AircraftModel model) {
        RequestId purchase = RequestId.newId();
        Aircraft aircraft = Aircraft.order(AircraftId.newId(), PLAYER, model,
                model == SMALL ? new CabinLayout(30, 6, 0) : new CabinLayout(200, 20, 10),
                new Registration("AM-7Q3K"), purchase, T0);
        aircraft.confirmPayment(purchase, INSTANT_DELIVERY, T0);
        aircraft.deliver(T0);
        aircraft.pullDomainEvents();
        return aircraft;
    }
}
