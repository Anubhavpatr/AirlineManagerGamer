package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.domain.model.HomeDashboard;

import java.util.List;

/**
 * Response contract v1 (ARCHITECTURE.md section 6). The shape is the same for every player.
 * Sections without a source yet: {@code airline} and {@code gameTime} are null, {@code routes} is
 * empty, badges are zero. {@code player} / {@code wallet} are null until their first event.
 */
record HomeResponse(Player player, Airline airline, Wallet wallet, GameTime gameTime,
                    List<Route> routes, Badges badges) {

    record Player(String id, String displayName, String avatarUrl, Integer rank) {
    }

    record Airline(String name, String hubIata) {
    }

    record Wallet(long cash, long credits, long prestige, long researchPoints) {
    }

    record GameTime(String now, int speed) {
    }

    record Route(String id, String from, String to, double fromLat, double fromLon, double toLat, double toLon) {
    }

    record Badges(int tasks, int research, int lottery, int stock) {
    }

    static HomeResponse from(HomeDashboard d) {
        String id = d.playerId().toString();
        return new HomeResponse(
                d.player().map(p -> new Player(id, p.displayName(), p.avatarUrl(), p.rank())).orElse(null),
                null,
                d.wallet().map(w -> new Wallet(w.cash(), w.credits(), w.prestige(), w.researchPoints())).orElse(null),
                null,
                List.of(),
                new Badges(0, 0, 0, 0));
    }
}
