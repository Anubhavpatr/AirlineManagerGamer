package com.airlinemanager.world.adapter.out.persistence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AirportPersistenceAdapterTest {

    @Test
    void searchTextIsMatchedLiterallyAndCaseInsensitively() {
        assertThat(AirportPersistenceAdapter.containsPattern("London")).isEqualTo("%london%");
        assertThat(AirportPersistenceAdapter.containsPattern("50%_off\\")).isEqualTo("%50\\%\\_off\\\\%");
    }
}
