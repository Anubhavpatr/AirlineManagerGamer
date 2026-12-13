package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

public interface GetRankingQuery {

    int PAGE_SIZE = 50;

    /**
     * @param tier {@code null} or blank for every tier, else a tier name ({@code progression.invalid_tier})
     * @param page from 0 ({@code progression.invalid_page} when negative); {@code null} means 0
     */
    RankingView ranking(PlayerId playerId, String tier, Integer page);
}
