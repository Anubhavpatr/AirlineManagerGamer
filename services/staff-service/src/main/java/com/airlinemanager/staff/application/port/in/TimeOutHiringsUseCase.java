package com.airlinemanager.staff.application.port.in;

/** The {@code staff.hiring-timeout} job's work: hirings the wallet has not answered in time. */
public interface TimeOutHiringsUseCase {

    /** At most this many workforces per transaction (ADR 0019). */
    int MAX_BATCH = 25;

    /** {@code claimed}: workforces locked; {@code handled}: hirings timed out. */
    record Batch(int claimed, int handled) {
    }

    /** One short transaction over at most {@code limit} workforces claimed {@code FOR UPDATE SKIP LOCKED}. */
    Batch timeOutBatch(int limit);
}
