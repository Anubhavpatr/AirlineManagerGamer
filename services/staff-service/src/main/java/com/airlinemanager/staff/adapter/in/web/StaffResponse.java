package com.airlinemanager.staff.adapter.in.web;

import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.domain.model.Characteristic;
import com.airlinemanager.staff.domain.model.ManagerRules;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingAreas;
import com.airlinemanager.staff.domain.model.TrainingGauges;
import com.airlinemanager.staff.domain.model.TrainingPoints;
import com.airlinemanager.staff.domain.model.TrainingStep;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code GET /api/staff} and the {@code POST /api/staff/retirement} answer (frozen, round 10 brief, A). Before the
 * first asset all zeros and {@code pendingHiring} {@code null}. {@code byAsset}: jobs per asset kind (decision D2).
 * Round 12 (brief T-g, additive): {@code levels}, {@code training} (the four areas in T-b order with their three
 * gauges in A, B, C order, the points {@code T[c]} and the pending training or {@code null}), {@code managers}, and
 * the level wages and training costs in {@code wages}.
 * Round 13 (brief U-e, additive): {@code perks}, the player's research perks; {@code wages.hiringCost},
 * {@code wages.trainingCost} and {@code managers.coverPerManager} are the effective values.
 */
record StaffResponse(int jobs, int agencyWorkers, int permanentWorkers, int idleWorkers, long dailyPayroll,
                     WagesDto wages, ByAssetDto byAsset, PendingHiringDto pendingHiring, LevelsDto levels,
                     TrainingDto training, ManagersDto managers, PerksDto perks) {

    record WagesDto(long agencyPerDay, long permanentPerDay, long hiringCost, long entryPerDay,
                    long professionalPerDay, long managerPerDay, Map<String, Long> trainingCost) {
    }

    record ByAssetDto(int hubs, int routes, int aircraft) {
    }

    record PendingHiringDto(String requestId, int workers, long cost) {
    }

    record LevelsDto(int recruits, Map<String, Integer> entry, Map<String, Integer> professional, int managers) {
    }

    record GaugeDto(String characteristic, int units, int size, int points) {
    }

    record AreaDto(String area, List<String> characteristics, int entry, int professional, List<GaugeDto> gauges) {
    }

    record TrainingDto(List<AreaDto> areas, Map<String, Integer> points, TrainingResponse pending) {
    }

    record ManagersDto(int managers, int coverPerManager, int covered, long savingPerDay, boolean overRatio,
                       long surchargePerDay) {
    }

    record PerksDto(int hiringDiscountPercent, int trainingDiscountPercent, int managerCoverBonus) {
    }

    static StaffResponse from(WorkforceView v) {
        StaffLevels l = v.levels();
        int cover = v.wages().coverPerManager();
        Map<String, Long> trainingCost = new LinkedHashMap<>();
        for (TrainingStep s : TrainingStep.values()) {
            trainingCost.put(s.name(), v.trainingCosts().perWorker(s));
        }
        return new StaffResponse(v.jobs(), v.agencyWorkers(), v.permanentWorkers(), v.idleWorkers(), v.dailyPayroll(),
                new WagesDto(v.wages().agencyPerDay(), v.wages().permanentPerDay(), v.wages().hiringCost(),
                        v.wages().entryPerDay(), v.wages().professionalPerDay(), v.wages().managerPerDay(),
                        trainingCost),
                new ByAssetDto(v.hubJobs(), v.routeJobs(), v.aircraftJobs()),
                v.pendingHiring().map(h -> new PendingHiringDto(h.requestId().toString(), h.workers(), h.cost()))
                        .orElse(null),
                new LevelsDto(l.recruits(), byArea(l.entry()), byArea(l.professional()), l.managers()),
                training(v),
                new ManagersDto(l.managers(), cover, ManagerRules.covered(l, cover), ManagerRules.savingPerDay(l, cover),
                        ManagerRules.overRatio(l, cover), ManagerRules.surchargePerDay(l, cover)),
                new PerksDto(v.perks().hiringDiscountPercent(), v.perks().trainingDiscountPercent(),
                        v.perks().managerCoverBonus()));
    }

    private static TrainingDto training(WorkforceView v) {
        StaffLevels l = v.levels();
        List<AreaDto> areas = TrainingAreas.all().stream().map(d -> new AreaDto(d.area().name(),
                d.characteristics().stream().map(Enum::name).toList(), l.entry(d.area()), l.professional(d.area()),
                TrainingGauges.gauges(d.area(), l).stream().map(g -> new GaugeDto(g.characteristic().name(), g.units(),
                        g.size(), g.points())).toList())).toList();
        TrainingPoints points = TrainingGauges.points(l);
        Map<String, Integer> byName = new LinkedHashMap<>();
        for (Characteristic c : Characteristic.values()) {
            byName.put(c.name(), points.of(c));
        }
        return new TrainingDto(areas, byName, v.pendingTraining().map(TrainingResponse::from).orElse(null));
    }

    private static Map<String, Integer> byArea(Map<TrainingArea, Integer> counts) {
        Map<String, Integer> byName = new LinkedHashMap<>();
        for (TrainingArea a : TrainingArea.values()) {
            byName.put(a.name(), counts.get(a));
        }
        return byName;
    }
}
