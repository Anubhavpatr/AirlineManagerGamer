package com.airlinemanager.homeview.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of {@code home_dashboard}. Nullable columns: a section is null until its first event.
 * {@code *_event_at} hold the occurredAt of the last applied event per source (order tolerance).
 */
@Entity
@Table(name = "home_dashboard")
class HomeDashboardJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "display_name", length = 50)
    private String displayName;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Column(name = "rank")
    private Integer rank;

    @Column(name = "player_event_at")
    private Instant playerEventAt;

    @Column(name = "cash")
    private Long cash;

    @Column(name = "credits")
    private Long credits;

    @Column(name = "prestige")
    private Long prestige;

    @Column(name = "research_points")
    private Long researchPoints;

    @Column(name = "wallet_event_at")
    private Instant walletEventAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Transient
    private boolean isNew;

    protected HomeDashboardJpaEntity() {
    }

    static HomeDashboardJpaEntity newRow(UUID playerId) {
        HomeDashboardJpaEntity e = new HomeDashboardJpaEntity();
        e.playerId = playerId;
        e.isNew = true;
        return e;
    }

    void applyPlayer(String displayName, String avatarUrl, Integer rank, Instant eventAt) {
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.rank = rank;
        this.playerEventAt = eventAt;
    }

    void applyWallet(Long cash, Long credits, Long prestige, Long researchPoints, Instant eventAt) {
        this.cash = cash;
        this.credits = credits;
        this.prestige = prestige;
        this.researchPoints = researchPoints;
        this.walletEventAt = eventAt;
    }

    void touch(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    String getDisplayName() { return displayName; }
    String getAvatarUrl() { return avatarUrl; }
    Integer getRank() { return rank; }
    Instant getPlayerEventAt() { return playerEventAt; }
    Long getCash() { return cash; }
    Long getCredits() { return credits; }
    Long getPrestige() { return prestige; }
    Long getResearchPoints() { return researchPoints; }
    Instant getWalletEventAt() { return walletEventAt; }
    Instant getUpdatedAt() { return updatedAt; }
}
