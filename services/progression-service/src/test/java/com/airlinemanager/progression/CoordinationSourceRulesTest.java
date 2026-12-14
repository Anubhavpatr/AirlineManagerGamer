package com.airlinemanager.progression;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR 0019 R1, the parts ArchUnit cannot see: no session-level advisory locks in SQL strings and no
 * {@code synchronized} (methods or blocks) in this service's main code. Scans {@code src/main/java}.
 */
class CoordinationSourceRulesTest {

    static final Path MAIN = Path.of("src", "main", "java");

    static final Pattern SESSION_ADVISORY_LOCK = Pattern.compile("pg_(try_)?advisory_lock(_shared)?\\s*\\(");
    static final Pattern SYNCHRONIZED = Pattern.compile("\\bsynchronized\\b");

    @Test
    void noSessionLevelAdvisoryLocks() throws IOException {
        assertThat(offending(SESSION_ADVISORY_LOCK))
                .as("use pg_advisory_xact_lock (AdvisoryLocks.lockForTransaction), never session-level locks")
                .isEmpty();
    }

    @Test
    void noSynchronized() throws IOException {
        assertThat(offending(SYNCHRONIZED))
                .as("coordination lives in the database; synchronized only guards one JVM")
                .isEmpty();
    }

    @Test
    void theScanSeesTheSources() throws IOException {
        assertThat(sources()).isNotEmpty();
    }

    private static List<String> offending(Pattern pattern) throws IOException {
        List<String> hits = new ArrayList<>();
        for (Path file : sources()) {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                if (line.startsWith("*") || line.startsWith("//") || line.startsWith("/*")) {
                    continue; // comments may name what is forbidden
                }
                if (pattern.matcher(line).find()) {
                    hits.add(file + ":" + (i + 1) + ": " + line);
                }
            }
        }
        return hits;
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            return files.filter(f -> f.toString().endsWith(".java")).toList();
        }
    }
}
