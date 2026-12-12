package com.airlinemanager.banking.application.port.in;

/** The payment timeout job's work (lease {@code banking.payment-timeout}). */
public interface TimeOutPaymentsUseCase {

    int MAX_BATCH = 25;

    /** One mini transaction: claims up to {@code limit} overdue loans {@code FOR UPDATE SKIP LOCKED} and handles each the domain still finds overdue. */
    Batch timeOutBatch(int limit);

    record Batch(int claimed, int handled) {
        public Batch {
            if (claimed < 0 || handled < 0 || handled > claimed) {
                throw new IllegalArgumentException("Invalid batch result " + claimed + "/" + handled);
            }
        }
    }
}
