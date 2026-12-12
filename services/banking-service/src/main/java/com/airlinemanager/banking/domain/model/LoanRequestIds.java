package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Wallet request ids of a loan: RFC 4122 version 5 (SHA-1, name based) in {@link #NAMESPACE} of
 * (brief section B):
 *
 * <ul>
 *   <li>{@code loan:<loanId>:disburse}</li>
 *   <li>{@code loan:<loanId>:installment:<k>} (k = the attempt number, 1, 2, …)</li>
 *   <li>{@code loan:<loanId>:repay:<n>} (n = the player's n-th repayment request of the loan)</li>
 *   <li>{@code loan:<loanId>:refund:<requestId>} (ours: the refund of a debit that arrived too late)</li>
 * </ul>
 *
 * Deterministic, so a recomputed or re-sent request carries the same id and the wallet (which
 * de-duplicates by request id, ADR 0006) never moves the money twice.
 */
public final class LoanRequestIds {

    /** Our fixed namespace; never change it. */
    public static final UUID NAMESPACE = UUID.fromString("0c6d2a51-8f3e-5b7a-9d41-27e8b5c6f0a3");

    private LoanRequestIds() {
    }

    public static RequestId disbursement(LoanId loanId) {
        return of("loan:" + require(loanId) + ":disburse");
    }

    public static RequestId installment(LoanId loanId, int number) {
        Preconditions.require(number >= 1, Loan.INVALID, "installment numbers start at 1");
        return of("loan:" + require(loanId) + ":installment:" + number);
    }

    public static RequestId repayment(LoanId loanId, int number) {
        Preconditions.require(number >= 1, Loan.INVALID, "repayment numbers start at 1");
        return of("loan:" + require(loanId) + ":repay:" + number);
    }

    public static RequestId refund(LoanId loanId, RequestId refunded) {
        Preconditions.requireNonNull(refunded, Loan.INVALID, "the refunded request is required");
        return of("loan:" + require(loanId) + ":refund:" + refunded);
    }

    private static LoanId require(LoanId loanId) {
        return Preconditions.requireNonNull(loanId, Loan.INVALID, "loanId is required");
    }

    private static RequestId of(String name) {
        return new RequestId(nameBased(NAMESPACE, name));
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
