package com.airlinemanager.research.application.port.in;

/** One job mini transaction on one claimed row. */
public enum JobRowOutcome {
    /** The row was changed. */
    APPLIED,
    /** The domain re-check found nothing to do (another replica was first, or the row changed). */
    NOTHING_DUE,
    /** Another transaction holds the row ({@code SKIP LOCKED}); a later run retries. */
    BUSY
}
