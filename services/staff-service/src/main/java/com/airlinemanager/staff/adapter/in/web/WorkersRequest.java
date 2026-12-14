package com.airlinemanager.staff.adapter.in.web;

/**
 * {@code POST /api/staff/hiring} and {@code POST /api/staff/retirement}. {@code workers} is checked by the domain
 * (missing or below 1: {@code staff.invalid_workers}, decision D7).
 */
record WorkersRequest(Integer workers) {
}
