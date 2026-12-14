package com.airlinemanager.homeview.adapter.in.messaging;

/** What this service knows about the Progression context's published language (ADR 0031). Our own copy. */
public final class ProgressionEvents {

    public static final String STANDING_TOPIC = "progression.standing.events.v1";
    public static final String STARS_CHANGED = "progression.StarsChanged";
    public static final String RANK_RECORDED = "progression.RankRecorded";

    private ProgressionEvents() {
    }
}
