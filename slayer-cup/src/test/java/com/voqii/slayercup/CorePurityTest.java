package com.voqii.slayercup;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The scoring core must stay pure Java: no server, TimingSystem, SimpleClans or PlaceholderAPI references. */
class CorePurityTest {
    private static final String[] FORBIDDEN = {"org/bukkit", "io/papermc", "me/makkuusen", "net/sacredlabyrinth", "me/clip"};

    @Test
    void coreReferencesNoPlatformClasses() throws IOException {
        Path core = Path.of("target", "classes", "com", "voqii", "slayercup", "core");
        assertTrue(Files.isDirectory(core), "compiled core classes not found at " + core.toAbsolutePath());
        List<String> hits = new ArrayList<>();
        int scanned = 0;
        try (Stream<Path> files = Files.walk(core)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".class"))::iterator) {
                scanned++;
                // Class and descriptor references live in CONSTANT_Utf8 entries as internal names (a/b/C).
                String pool = new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1);
                for (String f : FORBIDDEN) {
                    if (pool.contains(f)) {
                        hits.add(core.relativize(p) + " -> " + f);
                    }
                }
            }
        }
        assertTrue(scanned >= 20, "only " + scanned + " core classes scanned");
        assertEquals(List.of(), hits);
    }
}
