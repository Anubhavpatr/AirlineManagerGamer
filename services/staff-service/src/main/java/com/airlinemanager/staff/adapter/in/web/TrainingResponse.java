package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.domain.model.TrainingRequest;

/**
 * {@code POST /api/staff/training} (202) and {@code GET /api/staff/training/{requestId}} (round 12 brief T-g):
 * {@code status} is {@code PAYMENT_PENDING}, {@code TRAINED}, {@code REJECTED} or {@code TIMED_OUT}; {@code trained}
 * the workers actually trained, {@code null} unless {@code TRAINED}. Also the {@code training.pending} block of
 * {@code GET /api/staff}.
 */
record TrainingResponse(String requestId, String area, String step, int workers, long cost, String status,
                        Integer trained) {

    static TrainingResponse from(TrainingRequest t) {
        return new TrainingResponse(t.requestId().toString(), t.area().name(), t.step().name(), t.workers(), t.cost(),
                t.status().name(), t.trainedWorkers().orElse(null));
    }
}
