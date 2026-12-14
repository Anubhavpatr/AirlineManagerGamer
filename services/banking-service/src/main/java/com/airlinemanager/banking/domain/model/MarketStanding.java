package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.exception.ForecastPendingException;
import com.airlinemanager.banking.domain.exception.MarketCapacityExceededException;
import com.airlinemanager.banking.domain.exception.NoResultsYetException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.Collection;

/**
 * What a market loan is checked against (brief M-b), read under the player's lock and the rating row's lock when a
 * loan is taken (plain reads for a quote): the rating, the market principal outstanding over all banks, whether a
 * forecast waits for its judgement and whether banking has a structural profit of the player in the last 7 days.
 */
public record MarketStanding(Rating rating, long marketOutstanding, boolean forecastPending, boolean hasRecentResults) {

    public MarketStanding {
        Preconditions.requireNonNull(rating, Loan.INVALID, "rating is required");
        Preconditions.require(marketOutstanding >= 0, Loan.INVALID, "outstanding is never negative");
    }

    /** The outstanding of the player's market loans (express loans do not count: separate capacity). */
    public static long marketOutstanding(Collection<Loan> playerLoans) {
        return playerLoans.stream().filter(l -> l.kind() == LoanKind.MARKET).mapToLong(Loan::outstanding).sum();
    }

    /**
     * The checks of a quote: results first, then capacity (a quote ignores a pending forecast).
     *
     * @throws NoResultsYetException            {@code banking.no_results_yet}
     * @throws MarketCapacityExceededException {@code banking.market_capacity_exceeded}
     */
    public void requireQuotable(long principal) {
        if (!hasRecentResults) {
            throw new NoResultsYetException("No structural profit in the last " + MarketRules.RESULTS_WINDOW_DAYS
                    + " game days: nothing to forecast from");
        }
        long capacity = rating.marketCapacity();
        if (Math.addExact(marketOutstanding, principal) > capacity) {
            throw new MarketCapacityExceededException(capacity, marketOutstanding, "Rating " + rating + " allows "
                    + capacity + " of market loans; " + marketOutstanding + " is outstanding");
        }
    }

    /**
     * The checks of a new market loan, in this order: a pending forecast, then {@link #requireQuotable}.
     *
     * @throws ForecastPendingException {@code banking.forecast_pending}
     */
    public void requireCanBorrow(long principal) {
        if (forecastPending) {
            throw new ForecastPendingException("A market loan waits for its forecast to be judged: one at a time");
        }
        requireQuotable(principal);
    }
}
