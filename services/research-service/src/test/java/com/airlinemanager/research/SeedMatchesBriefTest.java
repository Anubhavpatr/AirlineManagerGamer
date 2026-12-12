package com.airlinemanager.research;

import com.airlinemanager.research.domain.Fixtures;
import com.airlinemanager.research.domain.model.Effect;
import com.airlinemanager.research.domain.model.EffectKind;
import com.airlinemanager.research.domain.model.GeneralRequirement;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.ResearchItem;
import com.airlinemanager.research.domain.model.ResearchKind;
import com.airlinemanager.research.domain.model.ResearchTree;
import com.airlinemanager.research.domain.model.Track;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tree seeded by {@code V1__create_research.sql} is exactly the brief's tree (built independently in
 * {@link Fixtures#briefTree()}): ids, levels, kinds, names, costs (aircraft: floor(price × 0.25) of the
 * fleet catalogue), durations, prerequisites, level rules and effects. Read as text: no database needed.
 */
class SeedMatchesBriefTest {

    static final Path V1 = Path.of("src", "main", "resources", "db", "migration", "V1__create_research.sql");
    static final Pattern ITEM = Pattern.compile("^\\('([A-Z0-9-]+)',\\s*'(\\w+)',\\s*(\\d+),\\s*'(\\w+)',\\s*'([^']+)',"
            + "\\s*(\\d+),\\s*(\\d+),\\s*(NULL|\\d+),\\s*(NULL|\\d+),\\s*'(\\w+)',\\s*(NULL|'[^']*'),\\s*(NULL|\\d+),"
            + "\\s*(\\d+)\\)[,;]$");
    static final Pattern PAIR = Pattern.compile("\\('([A-Z0-9-]+)',\\s*'([A-Z0-9-]+)'\\)");

    @Test
    void theSeedIsTheBriefsTree() throws IOException {
        ResearchTree seeded = parse();
        List<ResearchItem> expected = sorted(Fixtures.briefItems());
        List<ResearchItem> actual = sorted(seeded.items());
        assertThat(actual).hasSize(30);
        assertThat(actual).containsExactlyElementsOf(expected);
    }

    @Test
    void theSeedKeepsTheBriefsNumbers() throws IOException {
        ResearchTree seeded = parse();
        assertThat(seeded.require(ResearchId.of("AIR-MR-200")).cost()).isEqualTo(1_475_000);
        assertThat(seeded.require(ResearchId.of("AIR-MR-500")).duration()).isEqualTo(Duration.ofMinutes(180));
        assertThat(seeded.require(ResearchId.of("GEN-BANK-4")).cost()).isEqualTo(10_000_000);
        assertThat(seeded.require(ResearchId.of("GEN-CARGO-1")).duration()).isEqualTo(Duration.ofMinutes(10));
        assertThat(seeded.items().stream().filter(i -> i.track() == Track.AIRCRAFT)).hasSize(9);
    }

    private static List<ResearchItem> sorted(List<ResearchItem> items) {
        List<ResearchItem> copy = new ArrayList<>(items.stream().map(SeedMatchesBriefTest::withSortedPrerequisites).toList());
        copy.sort(Comparator.comparing(i -> i.id().value()));
        return copy;
    }

    private static ResearchItem withSortedPrerequisites(ResearchItem i) {
        return new ResearchItem(i.id(), i.track(), i.level(), i.kind(), i.name(), i.cost(), i.duration(),
                i.prerequisites().stream().sorted(Comparator.comparing(ResearchId::value)).toList(),
                i.requiresGeneral(), i.effect());
    }

    static ResearchTree parse() throws IOException {
        List<String> lines = Files.readAllLines(V1, StandardCharsets.UTF_8);
        Map<String, List<ResearchId>> prerequisites = new LinkedHashMap<>();
        boolean inPrerequisites = false;
        List<Matcher> rows = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.strip();
            if (line.startsWith("INSERT INTO research_prerequisite")) {
                inPrerequisites = true;
                continue;
            }
            if (line.startsWith("INSERT INTO research_item") || line.startsWith("CREATE")) {
                inPrerequisites = false;
            }
            if (inPrerequisites) {
                Matcher pair = PAIR.matcher(line);
                while (pair.find()) {
                    prerequisites.computeIfAbsent(pair.group(1), k -> new ArrayList<>()).add(ResearchId.of(pair.group(2)));
                }
                continue;
            }
            Matcher item = ITEM.matcher(line);
            if (item.matches()) {
                rows.add(item);
            }
        }
        List<ResearchItem> items = new ArrayList<>();
        for (Matcher m : rows) {
            GeneralRequirement requirement = m.group(8).equals("NULL") ? null
                    : new GeneralRequirement(Integer.parseInt(m.group(8)), Integer.parseInt(m.group(9)));
            String ref = m.group(11).equals("NULL") ? null : m.group(11).substring(1, m.group(11).length() - 1);
            Long value = m.group(12).equals("NULL") ? null : Long.parseLong(m.group(12));
            items.add(new ResearchItem(ResearchId.of(m.group(1)), Track.valueOf(m.group(2)), Integer.parseInt(m.group(3)),
                    ResearchKind.valueOf(m.group(4)), m.group(5), Long.parseLong(m.group(6)),
                    Duration.ofSeconds(Long.parseLong(m.group(7))), prerequisites.getOrDefault(m.group(1), List.of()),
                    requirement, new Effect(EffectKind.valueOf(m.group(10)), ref, value)));
        }
        return new ResearchTree(items);
    }
}
