package com.airlinemanager.operations.application.port.in;

/**
 * Applies a wallet answer to the daily result or the study that asked (found by request id under
 * {@code PESSIMISTIC_WRITE}). Idempotent by message id (inbox) and by state.
 */
public interface HandleWalletAnswerUseCase {

    Outcome handle(WalletAnswerCommand command);

    enum Outcome {
        /** The day is SETTLED. */
        DAY_SETTLED,
        /** The day is UNPAID; its loss is carried into the next settled day. */
        DAY_UNPAID,
        /** The study is COMPLETED. */
        STUDY_COMPLETED,
        /** The study is CANCELLED. */
        STUDY_CANCELLED,
        /** A study's fee came after its cancellation: refund requested. */
        REFUND_REQUESTED,
        /** A repeat, a late answer or one of the wrong kind. */
        NO_CHANGE,
        DUPLICATE_EVENT,
        /** Not one of this service's requests (another asker, a refund credit): ignored. */
        UNKNOWN_REQUEST
    }
}
