package com.airlinemanager.research.domain.model;

/**
 * The tabs of the tree: general research (source), aircraft research (source) and, since round 11, services
 * research (source; ADR 0038) and, since round 13, cargo research (source; ADR 0045). Consumers of {@code ResearchCompleted} that read the track must accept unknown
 * values.
 */
public enum Track { GENERAL, AIRCRAFT, SERVICES, CARGO }
