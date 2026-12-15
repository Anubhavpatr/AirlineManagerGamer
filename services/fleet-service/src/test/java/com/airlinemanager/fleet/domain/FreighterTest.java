package com.airlinemanager.fleet.domain;

import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.ModelSnapshot;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.domaincore.DomainException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.airlinemanager.fleet.domain.Fixtures.FREIGHTER;
import static com.airlinemanager.fleet.domain.Fixtures.INSTANT_DELIVERY;
import static com.airlinemanager.fleet.domain.Fixtures.NO_SEATS;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Freighters (round 13 brief U-c, ADR 0045): a cabin or cargo, never both; no seats on a freighter. */
class FreighterTest {

    @Test
    void aModelHasACabinOrCarriesCargo() {
        assertThat(FREIGHTER.snapshot().isFreighter()).isTrue();
        assertThat(FREIGHTER.snapshot().cargoTonnes()).isEqualTo(60);
        assertThat(SMALL.snapshot().isFreighter()).isFalse();
        assertThat(SMALL.snapshot().cargoTonnes()).isZero();
        assertThatThrownBy(() -> snapshot(0, 0)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> snapshot(48, 20)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> snapshot(48, -1)).isInstanceOf(DomainException.class);
    }

    @ParameterizedTest
    @CsvSource({"1,0,0", "0,1,0", "0,0,1"})
    void aFreighterRefusesAnySeat(int economy, int business, int first) {
        CabinLayout cabin = new CabinLayout(economy, business, first);
        assertThatThrownBy(() -> Aircraft.order(AircraftId.newId(), PLAYER, FREIGHTER, cabin,
                new Registration("AM-7Q3K"), RequestId.newId(), T0)).isInstanceOf(InvalidCabinException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.invalid_cabin");
        Aircraft delivered = delivered();
        assertThatThrownBy(() -> delivered.configureCabin(cabin, T0)).isInstanceOf(InvalidCabinException.class);
    }

    @Test
    void aPassengerAircraftRefusesAnEmptyCabin() {
        assertThatThrownBy(() -> Aircraft.order(AircraftId.newId(), PLAYER, SMALL, NO_SEATS,
                new Registration("AM-7Q3K"), RequestId.newId(), T0)).isInstanceOf(InvalidCabinException.class);
    }

    @Test
    void aFreighterIsBoughtAndAssignedLikeAnyAircraftAndSaysItsTonnes() {
        Aircraft freighter = delivered();
        freighter.assignTo(Fixtures.route(5000, 8, 6), 2, Fixtures.CLOCK, T0.plusSeconds(1));
        assertThat(freighter.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AircraftAssigned.class, e -> {
            assertThat(e.cargoTonnes()).isEqualTo(60);
            assertThat(e.cabin().seats()).isZero();
        });
    }

    static Aircraft delivered() {
        RequestId purchase = RequestId.newId();
        Aircraft aircraft = Aircraft.order(AircraftId.newId(), PLAYER, FREIGHTER, NO_SEATS,
                new Registration("AM-7Q3K"), purchase, T0);
        aircraft.confirmPayment(purchase, INSTANT_DELIVERY, T0);
        aircraft.deliver(T0);
        aircraft.pullDomainEvents();
        return aircraft;
    }

    static ModelSnapshot snapshot(int cabinUnits, int cargoTonnes) {
        return new ModelSnapshot(new AircraftModelId("KF-20"), "Kestrel 20F", 2200, 560, new RunwayCategory(3),
                cabinUnits, 0, 0, cargoTonnes);
    }
}
