package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.ResearchRequestIds;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import static com.airlinemanager.research.domain.Fixtures.PLAYER;
import static com.airlinemanager.research.domain.Fixtures.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pinned values come from Python's {@code uuid.uuid5} with the same namespace and names. */
class ResearchRequestIdsTest {

    @Test
    void namesAreTheBriefsUuidV5() {
        assertThat(ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 1).value())
                .isEqualTo(UUID.fromString("a1f140b4-9964-5bba-ac34-90ef93d7e4de"));
        assertThat(ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 2).value())
                .isEqualTo(UUID.fromString("63035b97-eb9e-56ad-917d-db47c52fb31b"));
        assertThat(ResearchRequestIds.budget(PLAYER, LocalDate.parse("2066-01-01")).value())
                .isEqualTo(UUID.fromString("5ad37e19-7635-5e51-bec5-49d132e27256"));
        assertThat(ResearchRequestIds.purchaseRefund(PLAYER, id("GEN-LAB-1"), 1).value())
                .isEqualTo(UUID.fromString("e63a85d5-4b37-58a1-8359-59bde45166de"));
    }

    @Test
    void idsAreVersion5AndDistinct() {
        ConversionId conversion = new ConversionId(UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001"));
        Set<UUID> all = Set.of(
                ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 1).value(),
                ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 3).value(),
                ResearchRequestIds.budget(PLAYER, LocalDate.parse("2066-01-02")).value(),
                ResearchRequestIds.labDebit(conversion).value(),
                ResearchRequestIds.labCredit(conversion).value(),
                ResearchRequestIds.labRefund(conversion).value());
        assertThat(all).hasSize(6).allSatisfy(u -> {
            assertThat(u.version()).isEqualTo(5);
            assertThat(u.variant()).isEqualTo(2);
        });
        assertThatThrownBy(() -> ResearchRequestIds.purchase(PLAYER, id("GEN-LAB-1"), 0))
                .isInstanceOf(InvariantViolationException.class);
    }
}
