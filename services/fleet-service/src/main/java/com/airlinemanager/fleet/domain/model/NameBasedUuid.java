package com.airlinemanager.fleet.domain.model;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * RFC 4122 version 5 UUIDs (SHA-1, name based) in fleet's own namespace: the same name always gives the
 * same id. Used for the aircraft of an order ({@code order:<orderId>:<n>}) and their derived request ids,
 * so a step repeated after a crash hits the primary key instead of creating a duplicate (ADR 0039).
 */
public final class NameBasedUuid {

    /** Fleet's namespace (a fixed random UUID; never change it, ids derived from it are stored). */
    public static final UUID FLEET_NAMESPACE = UUID.fromString("5c0f1e2a-8b7d-4c3e-9f11-a1c0ffee0039");

    private NameBasedUuid() {
    }

    public static UUID v5(String name) {
        return v5(FLEET_NAMESPACE, name);
    }

    public static UUID v5(UUID namespace, String name) {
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
