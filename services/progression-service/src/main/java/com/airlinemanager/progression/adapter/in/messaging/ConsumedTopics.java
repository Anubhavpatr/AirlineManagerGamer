package com.airlinemanager.progression.adapter.in.messaging;

/**
 * What this service knows about the published language of the contexts it listens to. Our own copy:
 * services never import each other's classes.
 */
public final class ConsumedTopics {

    public static final String RESULT_EVENTS = "operations.result.events.v1";
    public static final String DAILY_RESULT_SETTLED = "operations.DailyResultSettled";
    public static final String DAILY_RESULT_UNPAID = "operations.DailyResultUnpaid";

    public static final String WORLD_EVENTS = "world.world.events.v1";
    public static final String GAME_WORLD_STARTED = "world.GameWorldStarted";

    public static final String PLAYER_EVENTS = "player.player.events.v1";
    public static final String PLAYER_CREATED = "player.PlayerCreated";
    public static final String PLAYER_PROFILE_UPDATED = "player.PlayerProfileUpdated";

    public static final String RESEARCH_EVENTS = "research.research.events.v1";
    public static final String RESEARCH_COMPLETED = "research.ResearchCompleted";
    public static final String CHARACTERISTIC_POINTS = "CHARACTERISTIC_POINTS";

    private ConsumedTopics() {
    }
}
