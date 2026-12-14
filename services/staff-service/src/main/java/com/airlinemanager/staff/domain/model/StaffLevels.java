package com.airlinemanager.staff.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * The permanent workers of a workforce by level (round 12 brief T-a; source: recruit, entry, professional, manager):
 * {@code recruits} (untrained, what hiring produces), entry workers and professionals per {@link TrainingArea}, and
 * {@code managers} (no area). Immutable; {@link #permanent()} is the sum of the four levels.
 */
public record StaffLevels(int recruits, Map<TrainingArea, Integer> entry, Map<TrainingArea, Integer> professional,
                          int managers) {

    public static final String INVALID = "staff.invalid_levels";

    public StaffLevels {
        Preconditions.require(recruits >= 0 && managers >= 0, INVALID, "levels are never negative");
        entry = complete(entry);
        professional = complete(professional);
    }

    private static Map<TrainingArea, Integer> complete(Map<TrainingArea, Integer> byArea) {
        EnumMap<TrainingArea, Integer> copy = new EnumMap<>(TrainingArea.class);
        for (TrainingArea a : TrainingArea.values()) {
            Integer v = byArea == null ? null : byArea.get(a);
            int n = v == null ? 0 : v;
            Preconditions.require(n >= 0, INVALID, "levels are never negative");
            copy.put(a, n);
        }
        return Collections.unmodifiableMap(copy);
    }

    /** No permanent worker. */
    public static StaffLevels none() {
        return new StaffLevels(0, Map.of(), Map.of(), 0);
    }

    /** Only recruits (round 10's permanent workers). */
    public static StaffLevels recruitsOnly(int recruits) {
        return new StaffLevels(recruits, Map.of(), Map.of(), 0);
    }

    public int entry(TrainingArea area) {
        return entry.get(area);
    }

    public int professional(TrainingArea area) {
        return professional.get(area);
    }

    public int totalEntry() {
        return entry.values().stream().mapToInt(Integer::intValue).sum();
    }

    public int totalProfessional() {
        return professional.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** All permanent workers, whatever the level. */
    public int permanent() {
        return Math.addExact(Math.addExact(recruits, totalEntry()), Math.addExact(totalProfessional(), managers));
    }

    /** {@code permanent − managers}. */
    public int nonManagers() {
        return permanent() - managers;
    }

    /** {@code count} more recruits (a hiring). */
    public StaffLevels hire(int count) {
        Preconditions.require(count >= 0, INVALID, "count must not be negative");
        return new StaffLevels(Math.addExact(recruits, count), entry, professional, managers);
    }

    /** How many workers {@code step} in {@code area} can train now (T-c). */
    public int eligible(TrainingStep step, TrainingArea area) {
        Preconditions.requireNonNull(step, INVALID, "step is required");
        Preconditions.requireNonNull(area, INVALID, "area is required");
        return switch (step) {
            case ENTRY -> recruits;
            case PROFESSIONAL -> entry(area);
            case MANAGER -> professional(area);
        };
    }

    /** {@code count} workers (at most the eligible ones) moved up one step in {@code area}. */
    public StaffLevels train(TrainingStep step, TrainingArea area, int count) {
        Preconditions.require(count >= 0 && count <= eligible(step, area), INVALID,
                "cannot train more than the eligible workers");
        EnumMap<TrainingArea, Integer> e = new EnumMap<>(entry);
        EnumMap<TrainingArea, Integer> p = new EnumMap<>(professional);
        return switch (step) {
            case ENTRY -> {
                e.merge(area, count, Integer::sum);
                yield new StaffLevels(recruits - count, e, p, managers);
            }
            case PROFESSIONAL -> {
                e.merge(area, -count, Integer::sum);
                p.merge(area, count, Integer::sum);
                yield new StaffLevels(recruits, e, p, managers);
            }
            case MANAGER -> {
                p.merge(area, -count, Integer::sum);
                yield new StaffLevels(recruits, e, p, Math.addExact(managers, count));
            }
        };
    }

    /**
     * {@code count} workers retired (T-a, ours): recruits first, then entry workers, then professionals (each in area
     * order {@code GROUND}, {@code CABIN}, {@code COMMERCIAL}, {@code TECHNICAL}), managers last.
     */
    public StaffLevels retire(int count) {
        Preconditions.require(count >= 0 && count <= permanent(), INVALID, "cannot retire more than the permanent");
        int left = count;
        int r = take(recruits, left);
        left -= r;
        EnumMap<TrainingArea, Integer> e = new EnumMap<>(entry);
        for (TrainingArea a : TrainingArea.values()) {
            int t = take(e.get(a), left);
            e.put(a, e.get(a) - t);
            left -= t;
        }
        EnumMap<TrainingArea, Integer> p = new EnumMap<>(professional);
        for (TrainingArea a : TrainingArea.values()) {
            int t = take(p.get(a), left);
            p.put(a, p.get(a) - t);
            left -= t;
        }
        int m = take(managers, left);
        return new StaffLevels(recruits - r, e, p, managers - m);
    }

    private static int take(int available, int wanted) {
        return Math.min(available, wanted);
    }
}
