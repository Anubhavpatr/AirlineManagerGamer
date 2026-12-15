package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The wallet request id of a player's cargo day: RFC 4122 version 5 (SHA-1, name based) of
 * {@code cargo:<playerId>:<gameDay>} in {@link #NAMESPACE}. Deterministic, so the wallet (which de-duplicates by
 * request id, ADR 0006) never pays a day twice.
 */
public final class CargoRequestIds {

    /** Our fixed namespace; never change it. */
    public static final UUID NAMESPACE = UUID.fromString("b1d6f0a4-2f7c-5c3e-8a96-4e0d7c5b9f13");

    private CargoRequestIds() {
    }

    public static UUID day(PlayerId playerId, LocalDate gameDay) {
        Preconditions.requireNonNull(playerId, CargoDay.INVALID, "playerId is required");
        Preconditions.requireNonNull(gameDay, CargoDay.INVALID, "gameDay is required");
        return nameBased("cargo:" + playerId + ":" + gameDay);
    }

    private static UUID nameBased(String name) {
        MessageDigest sha1;
        try {
            sha1 = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is required by every Java platform", e);
        }
        sha1.update(ByteBuffer.allocate(16).putLong(NAMESPACE.getMostSignificantBits())
                .putLong(NAMESPACE.getLeastSignificantBits()).array());
        byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
        hash[6] = (byte) ((hash[6] & 0x0f) | 0x50); // version 5
        hash[8] = (byte) ((hash[8] & 0x3f) | 0x80); // IETF variant
        ByteBuffer b = ByteBuffer.wrap(hash, 0, 16);
        return new UUID(b.getLong(), b.getLong());
    }
}
