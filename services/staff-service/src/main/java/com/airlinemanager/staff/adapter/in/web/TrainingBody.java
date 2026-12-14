package com.airlinemanager.staff.adapter.in.web;

/**
 * {@code POST /api/staff/training} (round 12 brief T-g). Every field is checked by the domain: {@code area}
 * ({@code staff.invalid_area}), {@code step} ({@code staff.invalid_training_step}), {@code workers} 1..1000
 * ({@code staff.invalid_workers}).
 */
record TrainingBody(String area, String step, Integer workers) {
}
