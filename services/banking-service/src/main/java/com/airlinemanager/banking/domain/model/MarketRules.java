package com.airlinemanager.banking.domain.model;

/**
 * The fixed numbers of financial-markets loans (brief M-a and M-b; source where marked, else ours). Kept in one
 * place so ADR 0042 and the code cannot drift apart.
 */
public final class MarketRules {

    /** (source) The player forecasts the structural profit of game day {@code today + 8}. */
    public static final int FORECAST_DAYS_AHEAD = 8;
    /** A market loan needs a structural profit of the player in the last 7 game days ({@code today − 7 .. today}). */
    public static final int RESULTS_WINDOW_DAYS = 7;
    /** A market loan's rate never goes below 100 bp. */
    public static final int MIN_RATE_BP = 100;
    /** A new player's score ({@code BB}). */
    public static final int START_SCORE = 25;
    public static final int MIN_SCORE = 0;
    public static final int MAX_SCORE = 69;
    /** A forecast's magnitude is at most this (ours: far beyond any airline, keeps the arithmetic in a long). */
    public static final long MAX_FORECAST_ABS = 1_000_000_000_000L;

    private MarketRules() {
    }
}
