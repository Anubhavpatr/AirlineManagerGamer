package com.airlinemanager.cargo.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonProperty;

/** The two cargo characteristics by their frozen names. */
record CharacteristicsResponse(@JsonProperty("TRANSIT") int transit, @JsonProperty("COVERAGE") int coverage) {
}
