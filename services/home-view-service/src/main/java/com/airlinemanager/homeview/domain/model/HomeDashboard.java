package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * The Home screen read model of one player (CQRS projection, not an aggregate: it publishes no
 * events). Each section is owned by one source context and updated only from that context's
 * events.
 *
 * <p>Order tolerance (ARCHITECTURE.md section 6): for each source, the {@code occurredAt} of the
 * last applied event is kept, and an event that occurred earlier is ignored as stale. Events of
 * one aggregate already arrive in order (same Kafka key), so this guards against replays.
 */
public final class HomeDashboard {

    private final PlayerId playerId;
    private PlayerSection player;
    private Instant playerEventAt;
    private WalletSection wallet;
    private Instant walletEventAt;
    private Instant updatedAt;

    private HomeDashboard(PlayerId playerId, PlayerSection player, Instant playerEventAt,
                          WalletSection wallet, Instant walletEventAt, Instant updatedAt) {
        this.playerId = Preconditions.requireNonNull(playerId, "home.invalid_dashboard", "playerId is required");
        this.player = player;
        this.playerEventAt = playerEventAt;
        this.wallet = wallet;
        this.walletEventAt = walletEventAt;
        this.updatedAt = updatedAt;
    }

    /** A dashboard nothing has been projected into yet. */
    public static HomeDashboard empty(PlayerId playerId) {
        return new HomeDashboard(playerId, null, null, null, null, null);
    }

    public static HomeDashboard restore(PlayerId playerId, PlayerSection player, Instant playerEventAt,
                                        WalletSection wallet, Instant walletEventAt, Instant updatedAt) {
        return new HomeDashboard(playerId, player, playerEventAt, wallet, walletEventAt, updatedAt);
    }

    /** From {@code player.PlayerCreated}. @return false if the event is stale and was ignored */
    public boolean playerCreated(String displayName, String avatarUrl, int rank, Instant occurredAt, Instant now) {
        if (isStale(occurredAt, playerEventAt)) {
            return false;
        }
        player = new PlayerSection(displayName, avatarUrl, rank);
        playerEventAt = occurredAt;
        updatedAt = now;
        return true;
    }

    /** From {@code player.PlayerProfileUpdated}: keeps the rank. @return false if stale */
    public boolean playerProfileUpdated(String displayName, String avatarUrl, Instant occurredAt, Instant now) {
        if (isStale(occurredAt, playerEventAt)) {
            return false;
        }
        player = new PlayerSection(displayName, avatarUrl, player == null ? null : player.rank());
        playerEventAt = occurredAt;
        updatedAt = now;
        return true;
    }

    /** From {@code wallet.WalletOpened}. @return false if stale */
    public boolean walletOpened(WalletSection balances, Instant occurredAt, Instant now) {
        if (isStale(occurredAt, walletEventAt)) {
            return false;
        }
        wallet = Preconditions.requireNonNull(balances, "home.invalid_wallet_section", "Balances are required");
        walletEventAt = occurredAt;
        updatedAt = now;
        return true;
    }

    private static boolean isStale(Instant occurredAt, Instant lastApplied) {
        Preconditions.requireNonNull(occurredAt, "home.invalid_event", "occurredAt is required");
        return lastApplied != null && occurredAt.isBefore(lastApplied);
    }

    public PlayerId playerId() { return playerId; }
    public Optional<PlayerSection> player() { return Optional.ofNullable(player); }
    public Optional<Instant> playerEventAt() { return Optional.ofNullable(playerEventAt); }
    public Optional<WalletSection> wallet() { return Optional.ofNullable(wallet); }
    public Optional<Instant> walletEventAt() { return Optional.ofNullable(walletEventAt); }
    public Optional<Instant> updatedAt() { return Optional.ofNullable(updatedAt); }
}
