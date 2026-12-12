package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The wallet request id of a player's game day: RFC 4122 version 5 (SHA-1, name based) of
 * {@code operations:<playerId>:<gameDay>} in {@link #NAMESPACE}. Deterministic, so a recomputed day
 * asks with the same id and the wallet (which de-duplicates by request id, ADR 0006) never pays twice.
 */
public final class SettlementRequestIds {

    /** Our fixed namespace; never change it. */
    public static final UUID NAMESPACE = UUID.fromString("6f0e5b0c-6d1b-5d8e-9a51-0b7a3c2e4d10");

    private SettlementRequestIds() {
    }

    public static RequestId of(PlayerId playerId, LocalDate gameDay) {
        Preconditions.requireNonNull(playerId, PlayerId.INVALID, "playerId is required");
        Preconditions.requireNonNull(gameDay, DailyResult.INVALID, "gameDay is required");
        return new RequestId(nameBased(NAMESPACE, "operations:" + playerId + ":" + gameDay));
    }

    static UUID nameBased(UUID namespace, String name) {
        MessageDigest sha1;
        try {
            sha1 = MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-1 is required by every Java platform", e);
        }
        ByteBuffer ns = ByteBuffer.allocate(16);
        ns.putLong(namespace.getMostSignificantBits()).putLong(namespace.getLeastSignificantBits());
        sha1.update(ns.array());
        byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
        hash[6] = (byte) ((hash[6] & 0x0f) | 0x50); // version 5
        hash[8] = (byte) ((hash[8] & 0x3f) | 0x80); // IETF variant
        ByteBuffer b = ByteBuffer.wrap(hash, 0, 16);
        return new UUID(b.getLong(), b.getLong());
    }
}
