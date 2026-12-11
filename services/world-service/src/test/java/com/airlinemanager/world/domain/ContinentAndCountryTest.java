package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.domain.exception.ContinentNotFoundException;
import com.airlinemanager.world.domain.model.Continent;
import com.airlinemanager.world.domain.model.Country;
import com.airlinemanager.world.domain.model.CountryCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContinentAndCountryTest {

    @Test
    void sixContinentsInTheBrowserOrderWithCodesAndNames() {
        assertThat(Continent.values()).extracting(Continent::code).containsExactly("AF", "AS", "EU", "NA", "SA", "OC");
        assertThat(Continent.values()).extracting(Continent::displayName).containsExactly(
                "Africa", "Asia", "Europe", "North America", "South America", "Oceania");
    }

    @Test
    void parseIsLenientAboutCaseAndSpaces() {
        assertThat(Continent.parse("EU")).isEqualTo(Continent.EU);
        assertThat(Continent.parse(" oc ")).isEqualTo(Continent.OC);
        assertThat(Continent.parse("Na")).isEqualTo(Continent.NA);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "AN", "EUR", "Europe", "E", "XX"})
    void anythingElseIsAnUnknownContinent(String raw) {
        assertThatThrownBy(() -> Continent.parse(raw)).isInstanceOf(ContinentNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "world.continent_not_found");
    }

    @Test
    void countryHoldsCodeNameAndContinent() {
        Country fr = new Country(new CountryCode("FR"), "France", Continent.EU);
        assertThat(fr.code().code()).isEqualTo("FR");
        assertThat(fr.name()).isEqualTo("France");
        assertThat(fr.continent()).isEqualTo(Continent.EU);
        assertThat(fr).isEqualTo(new Country(new CountryCode("FR"), "France", Continent.EU));
    }

    @Test
    void countryInvariants() {
        CountryCode fr = new CountryCode("FR");
        assertThat(new Country(fr, "x".repeat(Country.MAX_NAME), Continent.EU).name()).hasSize(100);
        assertThatThrownBy(() -> new Country(fr, "x".repeat(Country.MAX_NAME + 1), Continent.EU))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_country");
        assertThatThrownBy(() -> new Country(fr, " ", Continent.EU)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Country(null, "France", Continent.EU)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Country(fr, "France", null)).isInstanceOf(InvariantViolationException.class);
    }
}
