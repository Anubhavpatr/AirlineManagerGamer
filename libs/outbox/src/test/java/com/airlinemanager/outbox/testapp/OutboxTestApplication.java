package com.airlinemanager.outbox.testapp;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Minimal app for integration tests. Lives outside {@code com.airlinemanager.outbox} on purpose:
 * it proves the auto-configuration registers the outbox entities for scanning.
 */
@SpringBootApplication
public class OutboxTestApplication {
}
