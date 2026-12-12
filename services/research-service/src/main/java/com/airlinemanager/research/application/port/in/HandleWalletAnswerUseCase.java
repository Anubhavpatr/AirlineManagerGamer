package com.airlinemanager.research.application.port.in;

/**
 * Applies a wallet answer to the research purchase or Lab conversion that asked (found by request id,
 * then locked {@code PESSIMISTIC_WRITE}). Idempotent by message id (inbox) and by state.
 */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    enum Outcome {
        /** The research is IN_PROGRESS. */
        RESEARCH_STARTED,
        /** The research is AVAILABLE again. */
        RESEARCH_REJECTED,
        /** The Lab debit went through: CASH credit requested. */
        LAB_CREDIT_REQUESTED,
        /** The Lab conversion is COMPLETED. */
        LAB_COMPLETED,
        /** The Lab conversion is CANCELLED. */
        LAB_CANCELLED,
        /** A debit came after its payment timed out: R$ refund requested. */
        REFUND_REQUESTED,
        /** A repeat, a late answer or one of the wrong kind. */
        NO_CHANGE,
        DUPLICATE_EVENT,
        /** Not one of this service's tracked requests (another asker, a budget or refund credit): ignored. */
        UNKNOWN_REQUEST
    }
}
