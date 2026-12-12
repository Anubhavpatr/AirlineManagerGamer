package com.airlinemanager.wallet.domain.cashflow;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.UUID;

/**
 * A keyset position in the history, which is ordered newest first by {@code (occurredAt DESC,
 * requestId DESC)}. A page "before" a cursor holds the rows strictly after it in that order.
 * {@code requestId} is unique, so the order is total: rows with equal {@code occurredAt} are never
 * lost or repeated across pages (ADR 0025).
 *
 * <p>Clients see an opaque string: base64url, without padding, of {@code <ISO-8601 instant>~<uuid>}.
 */
public record HistoryCursor(Instant occurredAt, UUID requestId) {

    public static final String INVALID = "wallet.invalid_cursor";
    static final char SEPARATOR = '~';
    static final int MAX_ENCODED_LENGTH = 200;

    public HistoryCursor {
        Preconditions.requireNonNull(occurredAt, INVALID, "Cursor time is required");
        Preconditions.requireNonNull(requestId, INVALID, "Cursor request id is required");
    }

    public String encode() {
        String raw = occurredAt.toString() + SEPARATOR + requestId;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws InvariantViolationException {@code wallet.invalid_cursor} when it was not made by {@link #encode()} */
    public static HistoryCursor decode(String encoded) {
        Preconditions.require(encoded != null && !encoded.isBlank() && encoded.length() <= MAX_ENCODED_LENGTH,
                INVALID, "Cursor is empty or too long");
        try {
            String raw = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            int at = raw.indexOf(SEPARATOR);
            Preconditions.require(at > 0 && at == raw.lastIndexOf(SEPARATOR), INVALID, "Malformed cursor");
            String uuid = raw.substring(at + 1);
            UUID requestId = UUID.fromString(uuid);
            Preconditions.require(requestId.toString().equals(uuid), INVALID, "Malformed cursor");
            return new HistoryCursor(Instant.parse(raw.substring(0, at)), requestId);
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw new InvariantViolationException(INVALID, "Malformed cursor");
        }
    }
}
