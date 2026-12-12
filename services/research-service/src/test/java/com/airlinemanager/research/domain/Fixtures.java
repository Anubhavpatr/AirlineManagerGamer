package com.airlinemanager.research.domain;

import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.GeneralRequirement;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchKind;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.Track;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The round 8 brief's tree (section A), built here from the brief's tables and rules, independently of
 * V1; {@code SeedMatchesBriefTest} checks that V1 seeds exactly this.
 */
public final class Fixtures {

    public static final PlayerId PLAYER = PlayerId.of("11111111-2222-3333-4444-555555555555");
    public static final PlayerId OTHER = PlayerId.of("99999999-2222-3333-4444-555555555555");
    public static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    /** Model prices of fleet-service's V2 catalogue (read only), for the nine gated models. */
    public static final List<Model> GATED_MODELS = List.of(
            new Model("AL-140", "Aerolis Swift 140", "WEST", 6, 3_600_000),
            new Model("AL-330", "Aerolis Horizon 330", "WEST", 9, 16_500_000),
            new Model("MR-170", "Meridian M170", "EAST", 6, 4_800_000),
            new Model("MR-200", "Meridian M200", "EAST", 7, 5_900_000),
            new Model("NS-230", "Norrsky Fjord 230", "EAST", 7, 7_200_000),
            new Model("NS-260", "Norrsky Fjord 260", "EAST", 8, 9_500_000),
            new Model("MR-300", "Meridian M300", "EAST", 8, 13_000_000),
            new Model("NS-400", "Norrsky Aurora 400", "EAST", 9, 21_000_000),
            new Model("MR-500", "Meridian M500", "EAST", 10, 29_000_000));

    public record Model(String id, String name, String branch, int category, long price) {
    }

    private static final String[] BANKS = {"HARBOUR", "NORTHLINE", "SUMMIT", "ATLAS"};
    private static final long[][] COSTS = { // BANK, LAB, TEAM, OFFICE per level
            {600_000, 500_000, 300_000, 300_000},
            {1_500_000, 1_200_000, 900_000, 900_000},
            {4_000_000, 3_000_000, 2_500_000, 2_500_000},
            {10_000_000, 8_000_000, 7_000_000, 7_000_000}};
    private static final int[] MINUTES = {5, 20, 60, 180};
    private static final String[] ROMAN = {"I", "II", "III", "IV"};

    private Fixtures() {
    }

    public static ResearchId id(String value) {
        return ResearchId.of(value);
    }

    public static Set<ResearchId> ids(String... values) {
        return Arrays.stream(values).map(ResearchId::of).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    public static ResearchTree briefTree() {
        return new ResearchTree(briefItems());
    }

    public static List<ResearchItem> briefItems() {
        List<ResearchItem> items = new ArrayList<>();
        for (int level = 1; level <= 4; level++) {
            GeneralRequirement levelRule = level == 1 ? null : new GeneralRequirement(level - 1, 3);
            List<ResearchId> levelItems = new ArrayList<>();
            String[] kinds = {"BANK", "LAB", "TEAM", "OFFICE"};
            for (int k = 0; k < kinds.length; k++) {
                ResearchId id = id("GEN-" + kinds[k] + "-" + level);
                levelItems.add(id);
                List<ResearchId> chain = level == 1 ? List.of() : List.of(id("GEN-" + kinds[k] + "-" + (level - 1)));
                Effect effect = switch (kinds[k]) {
                    case "BANK" -> Effect.of(EffectKind.BANK_UNLOCK, BANKS[level - 1], null);
                    case "LAB" -> Effect.of(EffectKind.LAB_LEVEL, null, (long) level);
                    case "TEAM" -> Effect.of(EffectKind.AUDIT_DISCOUNT_PERCENT, null, 10L * level);
                    default -> Effect.of(EffectKind.SIMULATION_DISCOUNT_PERCENT, null, 15L * level);
                };
                String name = switch (kinds[k]) {
                    case "BANK" -> titleCase(BANKS[level - 1]) + " Bank partnership";
                    case "LAB" -> "Research laboratory " + ROMAN[level - 1];
                    case "TEAM" -> "Marketing teams " + ROMAN[level - 1];
                    default -> "Marketing offices " + ROMAN[level - 1];
                };
                items.add(new ResearchItem(id, Track.GENERAL, level, ResearchKind.valueOf(kinds[k]), name,
                        COSTS[level - 1][k], Duration.ofMinutes(MINUTES[level - 1]), chain, levelRule, effect));
            }
            if (level == 1) {
                ResearchId cargo = id("GEN-CARGO-1");
                levelItems.add(cargo);
                items.add(new ResearchItem(cargo, Track.GENERAL, 1, ResearchKind.CARGO, "Cargo option", 800_000,
                        Duration.ofMinutes(10), List.of(), null, Effect.of(EffectKind.CARGO_UNLOCKED, null, null)));
            }
            items.add(new ResearchItem(id("GEN-BONUS-" + level), Track.GENERAL, level, ResearchKind.BONUS,
                    "Level " + level + " bonus", 0, Duration.ofMinutes(1), levelItems, levelRule,
                    Effect.of(EffectKind.CHARACTERISTIC_POINTS, null, 50L * level)));
        }
        String previousWest = null;
        String previousEast = null;
        for (Model m : GATED_MODELS) {
            String previous = m.branch().equals("WEST") ? previousWest : previousEast;
            int generalLevel = switch (m.category()) {
                case 8 -> 2;
                case 9 -> 3;
                case 10 -> 4;
                default -> 1;
            };
            int minutes = switch (m.category()) {
                case 5, 6 -> 15;
                case 7 -> 30;
                case 8 -> 60;
                case 9 -> 120;
                default -> 180;
            };
            items.add(new ResearchItem(id("AIR-" + m.id()), Track.AIRCRAFT, generalLevel, ResearchKind.AIRCRAFT,
                    m.name(), m.price() / 4, Duration.ofMinutes(minutes),
                    previous == null ? List.of() : List.of(id("AIR-" + previous)),
                    generalLevel == 1 ? null : new GeneralRequirement(generalLevel, 1),
                    Effect.of(EffectKind.AIRCRAFT_UNLOCK, m.id(), null)));
            if (m.branch().equals("WEST")) {
                previousWest = m.id();
            } else {
                previousEast = m.id();
            }
        }
        return items;
    }

    private static String titleCase(String s) {
        return s.charAt(0) + s.substring(1).toLowerCase();
    }
}
