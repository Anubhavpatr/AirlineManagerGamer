package com.airlinemanager.staff.application.port.in;

/**
 * The second claim of the {@code staff.hiring-timeout} job (round 12 brief T-c): trainings the wallet has not
 * answered in time.
 */
public interface TimeOutTrainingsUseCase {

    /** At most this many workforces per transaction (ADR 0019). */
    int MAX_BATCH = 25;

    /** {@code claimed}: workforces locked; {@code handled}: trainings timed out. */
    record Batch(int claimed, int handled) {
    }

    /** One short transaction over at most {@code limit} workforces claimed {@code FOR UPDATE SKIP LOCKED}. */
    Batch timeOutTrainingBatch(int limit);
}
