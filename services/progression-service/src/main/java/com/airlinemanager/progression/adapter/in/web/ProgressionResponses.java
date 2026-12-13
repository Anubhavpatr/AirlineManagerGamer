package com.airlinemanager.progression.adapter.in.web;

import com.airlinemanager.progression.application.port.in.CharacteristicPointsView;
import com.airlinemanager.progression.application.port.in.RankingView;
import com.airlinemanager.progression.application.port.in.StandingView;
import com.airlinemanager.progression.domain.model.Characteristic;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON bodies of the progression API (frozen, round 9 brief, A). Dates ISO. */
final class ProgressionResponses {

    private ProgressionResponses() {
    }

    record StandingResponse(int stars, String tier, long sevenDayAverage, String gameDay, List<Day> days, Next next) {

        static StandingResponse from(StandingView v) {
            return new StandingResponse(v.stars(), v.tier().name(), v.sevenDayAverage(),
                    v.gameDay() == null ? null : v.gameDay().toString(),
                    v.days().stream().map(d -> new Day(d.gameDay().toString(), d.structuralProfit(), d.recorded()))
                            .toList(),
                    v.next() == null ? null : new Next(v.next().stars(), v.next().threshold()));
        }
    }

    record Day(String gameDay, long structuralProfit, boolean recorded) {
    }

    record Next(int stars, long threshold) {
    }

    record RankingResponse(String gameDay, int players, int page, int pageSize, List<Line> entries, Line me) {

        static RankingResponse from(RankingView v) {
            return new RankingResponse(v.gameDay() == null ? null : v.gameDay().toString(), v.players(), v.page(),
                    v.pageSize(), v.entries().stream().map(Line::from).toList(),
                    v.me() == null ? null : Line.from(v.me()));
        }
    }

    record Line(int position, String playerId, String displayName, long sevenDayAverage, int stars, String tier) {

        static Line from(RankingView.Line l) {
            return new Line(l.position(), l.playerId().toString(), l.displayName(), l.sevenDayAverage(), l.stars(),
                    l.tier().name());
        }
    }

    record CharacteristicPointsResponse(long unallocated, Map<String, Integer> allocated, int capPerCharacteristic,
                                        int step) {

        static CharacteristicPointsResponse from(CharacteristicPointsView v) {
            Map<String, Integer> allocated = new LinkedHashMap<>();
            for (Characteristic c : Characteristic.values()) {
                allocated.put(c.name(), v.allocated().getOrDefault(c, 0));
            }
            return new CharacteristicPointsResponse(v.unallocated(), allocated, v.capPerCharacteristic(), v.step());
        }
    }
}
