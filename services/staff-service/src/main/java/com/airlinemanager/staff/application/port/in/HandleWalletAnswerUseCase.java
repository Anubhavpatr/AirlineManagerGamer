package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.AnswerOutcome;

/** Applies a wallet answer to the hiring or payroll day that asked. */
public interface HandleWalletAnswerUseCase {

    /** What happened; {@code applied} is set for {@code APPLIED} only. */
    record Outcome(Kind kind, AnswerOutcome applied) {

        public enum Kind { APPLIED, UNKNOWN_REQUEST, DUPLICATE_EVENT }

        public static Outcome of(Kind kind) {
            return new Outcome(kind, null);
        }

        public static Outcome applied(AnswerOutcome outcome) {
            return new Outcome(Kind.APPLIED, outcome);
        }
    }

    Outcome handle(WalletAnswerCommand command);
}
