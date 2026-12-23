package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The modules are the packages under com.nexora. Reads the imports, so a new cycle fails the build. */
class ArchitectureTest {

    private static final Path ROOT = Path.of("src/main/java/com/nexora");
    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?com\\.nexora\\.(\\w+)\\.", Pattern.MULTILINE);

    @Test
    void modulesDoNotDependOnEachOtherInCircles() throws IOException {
        Map<String, Set<String>> uses = dependencies();
        for (String module : uses.keySet()) {
            Set<String> reachable = new HashSet<>();
            uses.get(module).forEach(next -> collect(next, uses, reachable));
            assertThat(reachable).as("modules that %s needs, directly or not", module).doesNotContain(module);
        }
    }

    @Test
    void sharedCodeDependsOnNoModule() throws IOException {
        assertThat(dependencies().get("common")).isEmpty();
        assertThat(dependencies().get("normalization")).isEmpty();
    }

    @Test
    void controllersLeaveTransactionsToServices() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path file : files.filter(f -> f.toString().endsWith("Controller.java")).toList()) {
                assertThat(Files.readString(file)).as(file.toString()).doesNotContain("@Transactional");
            }
        }
    }

    /** scripts/check-dependencies.mjs accepts known vulnerabilities of these classes only because nothing here uses them. */
    @Test
    void springClassesWithOpenVulnerabilitiesAreNotUsed() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(file)).as(file.toString())
                        .doesNotContain("EndpointRequest", "PathRequest", "XsltView", "SseEmitter", "ServerSentEvent", "FragmentsRendering");
            }
        }
    }

    private static void collect(String module, Map<String, Set<String>> uses, Set<String> found) {
        if (found.add(module)) {
            uses.get(module).forEach(next -> collect(next, uses, found));
        }
    }

    private static Map<String, Set<String>> dependencies() throws IOException {
        Map<String, Set<String>> uses = new TreeMap<>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java") && !f.getParent().equals(ROOT)).toList()) {
                String module = ROOT.relativize(file).getName(0).toString();
                Set<String> targets = uses.computeIfAbsent(module, k -> new TreeSet<>());
                Matcher m = IMPORT.matcher(Files.readString(file));
                while (m.find()) {
                    if (!m.group(1).equals(module)) {
                        targets.add(m.group(1));
                    }
                }
            }
        }
        return uses;
    }
}
