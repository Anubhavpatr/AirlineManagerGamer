package com.airlinemanager.network.domain;

import com.airlinemanager.network.domain.model.AirportMarket;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.AuditPricing;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.DemandEstimator;
import com.airlinemanager.network.domain.model.DiscountCurve;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubPricing;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.MarketSize;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.PricingRule;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;
import com.airlinemanager.network.domain.model.RoutePricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Shared test data: real coordinates of seeded airports (world-service V2) and approximate market
 * numbers of our own (ADR 0014 style), plus the default game-design rules of ADR 0008 and 0015.
 */
public final class Fixtures {

    public static final AirportRef DXB = new AirportRef(new Iata("DXB"), new Coordinates(25.2528, 55.3644));
    public static final AirportRef LHR = new AirportRef(new Iata("LHR"), new Coordinates(51.4700, -0.4543));
    public static final AirportRef JFK = new AirportRef(new Iata("JFK"), new Coordinates(40.6413, -73.7781));
    /** Sharjah, about 17 km from DXB: too close for a route. */
    public static final AirportRef SHJ = new AirportRef(new Iata("SHJ"), new Coordinates(25.3286, 55.5172));

    public static final AirportProfile DXB_PROFILE = profile(DXB, "Dubai International", "Dubai", "AE", "United Arab Emirates",
            "AS", 10, 87_000_000, 5, 4_850);
    public static final AirportProfile LHR_PROFILE = profile(LHR, "Heathrow", "London", "GB", "United Kingdom", "EU", 10,
            80_000_000, 5, 4_500);
    public static final AirportProfile JFK_PROFILE = profile(JFK, "John F. Kennedy International", "New York", "US",
            "United States", "NA", 9, 62_000_000, 5, 3_600);
    public static final AirportProfile SHJ_PROFILE = profile(SHJ, "Sharjah International", "Sharjah", "AE",
            "United Arab Emirates", "AS", 8, 15_000_000, 3, 1_250);

    public static final PricingRule PRICING = new PricingRule(50_000, 100);
    public static final DiscountCurve DISCOUNT = new DiscountCurve(70, new BigDecimal("0.85"), 0);
    public static final RoutePricing ROUTE_PRICING = new RoutePricing(PRICING, DISCOUNT, 100);
    public static final HubPricing HUB_PRICING = new HubPricing(100_000, new BigDecimal("0.01"), new BigDecimal("0.5"));
    public static final AuditPricing AUDIT_PRICING = new AuditPricing(10_000);
    public static final DemandEstimator DEMAND = new DemandEstimator(0.001, 80, 15, 5);
    /** DXB and LHR market sizes with World's default rule (ADR 0023). */
    public static final RouteMarketSizes SIZES = new RouteMarketSizes(new MarketSize(10), new MarketSize(10));
    public static final Instant T0 = Instant.parse("2026-12-11T10:00:00Z");

    private Fixtures() {
    }

    public static AirportProfile profile(AirportRef ref, String name, String city, String countryCode, String countryName,
                                         String continent, int runwayCategory, long annualPassengers, int trafficStars,
                                         long taxPerFlight) {
        return new AirportProfile(new AirportMarket(ref, runwayCategory, annualPassengers, trafficStars, taxPerFlight),
                name, city, countryCode, countryName, continent);
    }

    /** The same profile with World's market size (ADR 0023). */
    public static AirportProfile withSize(AirportProfile p, int marketSize) {
        return new AirportProfile(p.market(), p.name(), p.city(), p.countryCode(), p.countryName(), p.continent(),
                new MarketSize(marketSize));
    }

    public static PlayerId player() {
        return new PlayerId(UUID.randomUUID());
    }

    /** A new DXB → LHR route, the first of its hub, with {@link #SIZES}, events already pulled. */
    public static Route pendingRoute(PlayerId player, RequestId debitRequestId) {
        Route route = Route.request(RouteId.newId(), player, HubId.newId(), DXB, LHR, ROUTE_PRICING, 0,
                debitRequestId, T0, SIZES);
        route.pullDomainEvents();
        return route;
    }
}
