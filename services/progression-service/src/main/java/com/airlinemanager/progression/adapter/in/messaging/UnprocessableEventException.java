package com.airlinemanager.progression.adapter.in.messaging;

/** The record can never be processed (bad shape, unknown version). Not retried: goes to the DLT. */
public class UnprocessableEventException extends RuntimeException {

    public UnprocessableEventException(String message) {
        super(message);
    }
}
