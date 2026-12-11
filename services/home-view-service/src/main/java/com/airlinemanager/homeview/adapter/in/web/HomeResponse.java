package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.domain.model.HomeDashboard;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Response contract v1 (ARCHITECTURE.md section 6). The shape is the same for every player.
 * Sections without a source yet: {@code airline} is null, {@code routes} is empty, badges are zero.
 * {@code player} / {@code wallet} / {@code gameTime} are null until their first event.
 * {@code gameTime.now} is ISO-8601 UTC in whole seconds.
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

    static HomeResponse from(HomeDashboard d,
                             Optional<com.airlinemanager.homeview.domain.model.GameTime> gameTime) {
        String id = d.playerId().toString();
        return new HomeResponse(
                d.player().map(p -> new Player(id, p.displayName(), p.avatarUrl(), p.rank())).orElse(null),
                null,
                d.wallet().map(w -> new Wallet(w.cash(), w.credits(), w.prestige(), w.researchPoints())).orElse(null),
                gameTime.map(t -> new GameTime(t.now().truncatedTo(ChronoUnit.SECONDS).toString(), t.speed()))
                        .orElse(null),
                List.of(),
                new Badges(0, 0, 0, 0));
    }
}
