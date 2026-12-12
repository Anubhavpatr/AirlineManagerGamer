package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Wallet request ids of this context: UUID v5 in {@link #NAMESPACE} of a name that says what is paid,
 * so a recomputed request asks with the same id and the wallet (which de-duplicates by request id,
 * ADR 0006) never moves money twice.
 *
 * <ul>
 *   <li>daily budget: {@code research:<playerId>:<gameDay>}</li>
 *   <li>purchase, first attempt: {@code research:<playerId>:<researchId>} (the brief's name); attempt
 *       {@code k >= 2}: {@code research:<playerId>:<researchId>:<k>}, because the wallet replays the stored
 *       rejection of a repeated id (decision log, item 1)</li>
 *   <li>refund of a late purchase debit: {@code research:<playerId>:<researchId>:<k>:refund}</li>
 *   <li>Lab: {@code lab:<conversionId>:debit}, {@code lab:<conversionId>:credit}, {@code lab:<conversionId>:refund}</li>
 * </ul>
 */
public final class ResearchRequestIds {

    /** Our fixed namespace; never change it. */
    public static final UUID NAMESPACE = UUID.fromString("3b0f7c62-1d4e-5a9b-8c21-7e5d0a6f9b34");

    private ResearchRequestIds() {
    }

    public static RequestId budget(PlayerId playerId, LocalDate gameDay) {
        Preconditions.requireNonNull(gameDay, ResearchCursor.INVALID, "gameDay is required");
        return of("research:" + requirePlayer(playerId) + ":" + gameDay);
    }

    public static RequestId purchase(PlayerId playerId, ResearchId researchId, int attempt) {
        return of(purchaseName(playerId, researchId, attempt));
    }

    public static RequestId purchaseRefund(PlayerId playerId, ResearchId researchId, int attempt) {
        String name = "research:" + requirePlayer(playerId) + ":" + requireResearch(researchId) + ":"
                + requireAttempt(attempt) + ":refund";
        return of(name);
    }

    public static RequestId labDebit(ConversionId id) {
        return of("lab:" + requireConversion(id) + ":debit");
    }

    public static RequestId labCredit(ConversionId id) {
        return of("lab:" + requireConversion(id) + ":credit");
    }

    public static RequestId labRefund(ConversionId id) {
        return of("lab:" + requireConversion(id) + ":refund");
    }

    static String purchaseName(PlayerId playerId, ResearchId researchId, int attempt) {
        String base = "research:" + requirePlayer(playerId) + ":" + requireResearch(researchId);
        return requireAttempt(attempt) == 1 ? base : base + ":" + attempt;
    }

    private static RequestId of(String name) {
        return new RequestId(NameBasedUuid.v5(NAMESPACE, name));
    }

    private static PlayerId requirePlayer(PlayerId playerId) {
        return Preconditions.requireNonNull(playerId, PlayerId.INVALID, "playerId is required");
    }

    private static ResearchId requireResearch(ResearchId researchId) {
        return Preconditions.requireNonNull(researchId, ResearchId.INVALID, "researchId is required");
    }

    private static ConversionId requireConversion(ConversionId id) {
        return Preconditions.requireNonNull(id, ConversionId.INVALID, "conversionId is required");
    }

    private static int requireAttempt(int attempt) {
        Preconditions.require(attempt >= 1, ResearchPayment.INVALID, "attempt is at least 1");
        return attempt;
    }
}
