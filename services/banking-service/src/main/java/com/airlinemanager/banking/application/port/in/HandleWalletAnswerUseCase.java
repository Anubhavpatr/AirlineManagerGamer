package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.AnswerOutcome;

/**
 * Applies a wallet answer to the loan that asked (found by request id, then locked: player, then loan
 * row). Idempotent by message id (inbox) and by state.
 */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    /** @param applied what the answer did, or {@code null} for a duplicate or an unknown request */
    record Outcome(Kind kind, AnswerOutcome applied) {

        public enum Kind { APPLIED, DUPLICATE_EVENT, UNKNOWN_REQUEST }

        public static Outcome applied(AnswerOutcome applied) {
            return new Outcome(Kind.APPLIED, applied);
        }

        public static Outcome of(Kind kind) {
            return new Outcome(kind, null);
        }
    }
}
