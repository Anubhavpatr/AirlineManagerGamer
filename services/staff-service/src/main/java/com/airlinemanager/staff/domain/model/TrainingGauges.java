package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Gauges and points (round 12 brief T-d; source: a gauge per area turns into points; sizes and values ours). Per
 * area with {@code e} entry workers and {@code p} professionals: gauge A fills with {@code e + p} units, B with
 * {@code p}, C with {@code floor(p / 2)}; every {@value #GAUGE_SIZE} units give {@value #POINTS_PER_GAUGE} points to
 * the gauge's characteristic. {@code T[c]} is the sum over the four areas, capped at {@value #CAP}. Derived from the
 * current headcounts, never accumulated. Managers give no points.
 */
public final class TrainingGauges {

    public static final int GAUGE_SIZE = 40;
    public static final int POINTS_PER_GAUGE = 10;
    public static final int CAP = 150;

    private TrainingGauges() {
    }

    /** One gauge: its characteristic, the units it holds ({@code e + p}, {@code p} or {@code floor(p / 2)}), its size and points. */
    public record Gauge(Characteristic characteristic, int units, int size, int points) {
    }

    /** The area's three gauges, in A, B, C order. */
    public static List<Gauge> gauges(TrainingArea area, StaffLevels levels) {
        Preconditions.requireNonNull(levels, StaffLevels.INVALID, "levels are required");
        List<Characteristic> abc = TrainingAreas.characteristics(area);
        int e = levels.entry(area);
        int p = levels.professional(area);
        return List.of(gauge(abc.get(0), e + p), gauge(abc.get(1), p), gauge(abc.get(2), p / 2));
    }

    static Gauge gauge(Characteristic characteristic, int units) {
        return new Gauge(characteristic, units, GAUGE_SIZE, POINTS_PER_GAUGE * (units / GAUGE_SIZE));
    }

    /** {@code T[c]}: the gauges' points summed over the four areas, capped at {@value #CAP}. */
    public static TrainingPoints points(StaffLevels levels) {
        Map<Characteristic, Integer> sum = new EnumMap<>(Characteristic.class);
        for (Characteristic c : Characteristic.values()) {
            sum.put(c, 0);
        }
        for (TrainingArea area : TrainingArea.values()) {
            for (Gauge g : gauges(area, levels)) {
                sum.merge(g.characteristic(), g.points(), Integer::sum);
            }
        }
        sum.replaceAll((c, v) -> Math.min(CAP, v));
        return new TrainingPoints(sum);
    }
}
