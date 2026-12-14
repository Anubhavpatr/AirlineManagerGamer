package com.airlinemanager.contracttesting;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * The {@link ObjectMapper} a consumer's listener gets in production: Spring Boot builds it with
 * {@link Jackson2ObjectMapperBuilder} (unknown properties ignored, ISO dates, Java time module), so a pact
 * test reads the example the way the running service would.
 */
public final class ContractJson {

    private ContractJson() {
    }

    public static ObjectMapper bootObjectMapper() {
        return Jackson2ObjectMapperBuilder.json().build();
    }
}
