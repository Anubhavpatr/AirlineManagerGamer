package com.airlinemanager.world.config;

import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.MarketSizeRule;
import com.airlinemanager.world.domain.model.TaxPerFlightRule;
import com.airlinemanager.world.domain.model.TrafficStarsRule;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Airport market rules (ADR 0014, market size ADR 0023), {@code app.world.market}. A missing value
 * falls back to the default in {@link AirportMarketRules#DEFAULT}; invalid values stop the start-up.
 *
 * @param trafficStarsFrom yearly passengers needed for 2, 3, 4 and 5 stars (exactly four, increasing)
 * @param taxPerFlightBase tax per flight of an airport without passengers, whole CASH
 * @param taxPerFlightPassengersPerUnit yearly passengers per extra CASH unit of tax
 * @param marketSizeFrom yearly passengers needed for market sizes 2 to 10 (exactly nine, increasing)
 */
@ConfigurationProperties(prefix = "app.world.market")
public record MarketProperties(List<Long> trafficStarsFrom, Long taxPerFlightBase,
                               Long taxPerFlightPassengersPerUnit, List<Long> marketSizeFrom) {

    AirportMarketRules toRules() {
        TrafficStarsRule stars = TrafficStarsRule.DEFAULT;
        if (trafficStarsFrom != null) {
            if (trafficStarsFrom.size() != 4) {
                throw new IllegalArgumentException(
                        "app.world.market.traffic-stars-from needs four thresholds (2 to 5 stars)");
            }
            stars = new TrafficStarsRule(trafficStarsFrom.get(0), trafficStarsFrom.get(1),
                    trafficStarsFrom.get(2), trafficStarsFrom.get(3));
        }
        TaxPerFlightRule tax = new TaxPerFlightRule(
                taxPerFlightBase != null ? taxPerFlightBase : TaxPerFlightRule.DEFAULT.base(),
                taxPerFlightPassengersPerUnit != null ? taxPerFlightPassengersPerUnit
                        : TaxPerFlightRule.DEFAULT.passengersPerUnit());
        MarketSizeRule size = marketSizeFrom != null ? new MarketSizeRule(marketSizeFrom) : MarketSizeRule.DEFAULT;
        return new AirportMarketRules(stars, tax, size);
    }
}
