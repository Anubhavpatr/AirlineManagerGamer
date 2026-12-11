package com.airlinemanager.homeview.domain;

import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.PlayerSection;
import com.airlinemanager.homeview.domain.model.WalletSection;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class HomeDashboardTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");
    static final Instant NOW = T0.plusSeconds(3600);
    final HomeDashboard dashboard = HomeDashboard.empty(new PlayerId(UUID.randomUUID()));

    @Test
    void emptyDashboardHasNoSections() {
        assertThat(dashboard.player()).isEmpty();
        assertThat(dashboard.wallet()).isEmpty();
    }

    @Test
    void sectionsAreFilledIndependently() {
        assertThat(dashboard.walletOpened(new WalletSection(5_000_000, 100, 0, 0), T0, NOW)).isTrue();
        assertThat(dashboard.player()).isEmpty();

        assertThat(dashboard.playerCreated("pilot1", null, 1, T0, NOW)).isTrue();
        assertThat(dashboard.player()).contains(new PlayerSection("pilot1", null, 1));
        assertThat(dashboard.wallet()).contains(new WalletSection(5_000_000, 100, 0, 0));
        assertThat(dashboard.updatedAt()).contains(NOW);
    }

    @Test
    void profileUpdateKeepsTheRank() {
        dashboard.playerCreated("pilot1", null, 3, T0, NOW);

        assertThat(dashboard.playerProfileUpdated("Captain", "https://cdn.example.com/a.png", T0.plusSeconds(1), NOW))
                .isTrue();
        assertThat(dashboard.player()).contains(new PlayerSection("Captain", "https://cdn.example.com/a.png", 3));
    }

    @Test
    void olderEventOfTheSameSourceIsIgnored() {
        dashboard.playerCreated("pilot1", null, 1, T0, NOW);
        dashboard.playerProfileUpdated("Captain", null, T0.plusSeconds(10), NOW);

        assertThat(dashboard.playerProfileUpdated("Replayed", null, T0.plusSeconds(5), NOW)).isFalse();
        assertThat(dashboard.playerCreated("pilot1", null, 1, T0, NOW)).isFalse();
        assertThat(dashboard.player().orElseThrow().displayName()).isEqualTo("Captain");
    }

    @Test
    void sourcesAreOrderedSeparately() {
        dashboard.playerProfileUpdated("Captain", null, T0.plusSeconds(10), NOW);

        // A wallet event that occurred before the last player event still applies: different source.
        assertThat(dashboard.walletOpened(new WalletSection(1, 1, 1, 1), T0, NOW)).isTrue();
    }

    @Test
    void profileUpdateBeforeCreationLeavesRankUnknown() {
        dashboard.playerProfileUpdated("Captain", null, T0, NOW);

        assertThat(dashboard.player()).contains(new PlayerSection("Captain", null, null));
    }
}
