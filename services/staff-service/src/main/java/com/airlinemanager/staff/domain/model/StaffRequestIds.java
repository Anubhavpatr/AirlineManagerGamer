package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Deterministic wallet request ids (the wallet de-duplicates by request id): a refund of a hiring request
 * ({@code staff.refund:<requestId>}) and the payroll of a player's game day ({@code staff.payroll:<playerId>:<day>}).
 */
public final class StaffRequestIds {

    public static final String INVALID = "staff.invalid_request_id";

    private StaffRequestIds() {
    }

    public static UUID refund(UUID hiringRequestId) {
        Preconditions.requireNonNull(hiringRequestId, INVALID, "hiringRequestId is required");
        return name("staff.refund:" + hiringRequestId);
    }

    public static UUID payroll(PlayerId playerId, LocalDate gameDay) {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        return name("staff.payroll:" + playerId + ":" + gameDay);
    }

    private static UUID name(String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }
}
