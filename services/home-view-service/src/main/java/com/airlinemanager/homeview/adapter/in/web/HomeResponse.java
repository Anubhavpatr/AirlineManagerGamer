package com.airlinemanager.homeview.adapter.in.web;

import com.airlinemanager.homeview.domain.model.HomeDashboard;
import com.airlinemanager.homeview.domain.model.HomeFleet;
import com.airlinemanager.homeview.domain.model.HomeHub;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.HomeRoute;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Response contract v1 (ARCHITECTURE.md section 6). The shape is the same for every player.
 * Sections without a source yet: {@code airline} is null, badges are zero. {@code routes} holds the
 * player's open routes ({@code []} if none). {@code fleet} (additive, ADR 0012) holds the aircraft
 * count and how many of them are on no route, and (additive, ADR 0020) {@code onOrder}, the paid
 * aircraft still in delivery; null until the player's first fleet event.
 * {@code hubs} (additive, ADR 0014) holds the player's opened hubs in the order they were opened
 * ({@code []} until the first {@code network.HubOpened}: the frontend then asks for the first hub).
 * {@code operations} (additive, ADR 0023) is the latest daily result of the Operations context:
 * {@code gameDay} (ISO date), {@code revenue}, {@code costs}, {@code profit} (whole CASH) and
 * {@code unpaid}; null until the first result. On an unpaid day {@code revenue} and {@code costs} are
 * null and {@code profit} is minus the amount the wallet could not take.
 * Round 9 (additive, ADR 0031): {@code operations.lastSevenDays} ({@code gameDay}, {@code profit},
 * {@code structuralProfit} null for older events), oldest first; an unpaid day with the round 9 fields fills
 * {@code revenue} and {@code costs}. {@code standing} ({@code stars}, {@code tier}, {@code sevenDayAverage},
 * {@code gameDay}, {@code position} and {@code players} null until the first {@code RankRecorded}, and the
 * {@code positions} of the last seven snapshots) is null until the first progression event.
 * {@code player} / {@code wallet} / {@code gameTime} are null until their first event.
 * {@code gameTime.now} is ISO-8601 UTC in whole seconds.
 */
record HomeResponse(Player player, Airline airline, Wallet wallet, GameTime gameTime,
                    List<Route> routes, Fleet fleet, List<Hub> hubs, Badges badges, Operations operations,
                    Standing standing) {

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

    record Fleet(int aircraft, int unassigned, int onOrder) {
    }

    record Hub(String hubId, String iata, double latitude, double longitude) {
    }

    record Badges(int tasks, int research, int lottery, int stock) {
    }

    record Operations(String gameDay, Long revenue, Long costs, long profit, boolean unpaid,
                      List<ResultDay> lastSevenDays) {
    }

    record ResultDay(String gameDay, long profit, Long structuralProfit) {
    }

    record Standing(int stars, String tier, long sevenDayAverage, String gameDay, Integer position, Integer players,
                    List<Position> positions) {
    }

    record Position(String gameDay, int position) {
    }

    static HomeResponse from(HomeDashboard d,
                             Optional<com.airlinemanager.homeview.domain.model.GameTime> gameTime,
                             List<HomeRoute> routes,
                             Optional<HomeFleet> fleet,
                             List<HomeHub> hubs,
                             Optional<HomeOperations> operations) {
        return from(d, gameTime, routes, fleet, hubs, operations, Optional.empty());
    }

    static HomeResponse from(HomeDashboard d,
                             Optional<com.airlinemanager.homeview.domain.model.GameTime> gameTime,
                             List<HomeRoute> routes,
                             Optional<HomeFleet> fleet,
                             List<HomeHub> hubs,
                             Optional<HomeOperations> operations,
                             Optional<HomeStanding> standing) {
        String id = d.playerId().toString();
        return new HomeResponse(
                d.player().map(p -> new Player(id, p.displayName(), p.avatarUrl(), p.rank())).orElse(null),
                null,
                d.wallet().map(w -> new Wallet(w.cash(), w.credits(), w.prestige(), w.researchPoints())).orElse(null),
                gameTime.map(t -> new GameTime(t.now().truncatedTo(ChronoUnit.SECONDS).toString(), t.speed()))
                        .orElse(null),
                routes.stream().map(HomeResponse::route).toList(),
                fleet.map(f -> new Fleet(f.aircraftCount(), f.unassignedCount(), f.onOrderCount())).orElse(null),
                hubs.stream().map(HomeResponse::hub).toList(),
                new Badges(0, 0, 0, 0),
                operations.filter(o -> o.gameDay().isPresent()).map(HomeResponse::operations).orElse(null),
                standing.filter(HomeStanding::isKnown).map(HomeResponse::standing).orElse(null));
    }

    private static Route route(HomeRoute r) {
        return new Route(r.id().toString(), r.from().code(), r.to().code(),
                r.fromPosition().lat(), r.fromPosition().lon(), r.toPosition().lat(), r.toPosition().lon());
    }

    private static Operations operations(HomeOperations o) {
        return new Operations(o.gameDay().orElseThrow().toString(), o.revenue().orElse(null), o.costs().orElse(null),
                o.profit(), o.isUnpaid(), o.lastSevenDays().stream()
                .map(r -> new ResultDay(r.gameDay().toString(), r.profit(), r.structuralProfit())).toList());
    }

    private static Standing standing(HomeStanding s) {
        return new Standing(s.stars(), s.tier(), s.sevenDayAverage(), s.gameDay().orElseThrow().toString(),
                s.position().orElse(null), s.players().orElse(null), s.positions().stream()
                .map(p -> new Position(p.gameDay().toString(), p.position())).toList());
    }

    private static Hub hub(HomeHub h) {
        return new Hub(h.id().toString(), h.iata().code(), h.position().lat(), h.position().lon());
    }
}
