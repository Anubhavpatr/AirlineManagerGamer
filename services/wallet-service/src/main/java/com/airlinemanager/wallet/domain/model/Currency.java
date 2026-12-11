package com.airlinemanager.wallet.domain.model;

/**
 * The game's currencies. Rename here (and in a migration for stored rows) if the game design uses
 * other names.
 */
public enum Currency {
    /** In-game money ($). */
    CASH,
    /** Premium currency (C coin). */
    CREDITS,
    /** Reputation (pink jersey icon). */
    PRESTIGE,
    /** Spent on research (flask icon). */
    RESEARCH_POINTS
}
