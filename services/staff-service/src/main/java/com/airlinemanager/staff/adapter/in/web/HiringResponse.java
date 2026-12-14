package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.domain.model.HiringRequest;

/**
 * {@code POST /api/staff/hiring} (202) and {@code GET /api/staff/hiring/{requestId}}: {@code status} is
 * {@code PAYMENT_PENDING}, {@code HIRED}, {@code REJECTED} or {@code TIMED_OUT}.
 */
record HiringResponse(String requestId, int workers, long cost, String status) {

    static HiringResponse from(HiringRequest h) {
        return new HiringResponse(h.requestId().toString(), h.workers(), h.cost(), h.status().name());
    }
}
