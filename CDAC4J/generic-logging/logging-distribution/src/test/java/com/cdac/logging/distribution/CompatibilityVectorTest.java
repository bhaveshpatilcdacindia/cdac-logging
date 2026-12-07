package com.cdac.logging.distribution;

import com.cdac.logging.core.configuration.YamlSubsetParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompatibilityVectorTest {

    private static Path resolveVectorsDir() {
        Path direct = Path.of("../spec/compatibility-vectors");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        return Path.of("spec/compatibility-vectors");
    }

    @Test
    void executesAllSharedCompatibilityVectors(@TempDir Path tempDir) throws Exception {
        Path vectorsDir = resolveVectorsDir();

        assertJsonVector(vectorsDir.resolve("01-level-filtering.json"), tempDir.resolve("v1"));
        assertJsonVector(vectorsDir.resolve("02-logger-hierarchy.json"), tempDir.resolve("v2"));
        assertYamlLineVector(vectorsDir.resolve("03-yaml-config-vector.json"), tempDir.resolve("v3"));
        assertJsonVector(vectorsDir.resolve("04-structured-json.json"), tempDir.resolve("v4"));
        assertJsonVector(vectorsDir.resolve("05-correlation-context.json"), tempDir.resolve("v5"));
        assertJsonVector(vectorsDir.resolve("06-exception-semantics.json"), tempDir.resolve("v6"));
        assertRollingVector(vectorsDir.resolve("07-rolling-file.json"), tempDir.resolve("v7"));
        assertJsonVector(vectorsDir.resolve("08-filters-and-processors.json"), tempDir.resolve("v8"));
    }

    @SuppressWarnings("unchecked")
    private static void assertJsonVector(Path vectorFile, Path outDir) throws Exception {
        Map<String, Object> vector = CompatibilityVectorRunner.executeVector(vectorFile, outDir);
        List<String> lines = Files.readAllLines(outDir.resolve("events.jsonl"), StandardCharsets.UTF_8)
                .stream().filter(s -> !s.isBlank()).toList();
        List<Object> expectedList = (List<Object>) vector.get("expected");
        assertEquals(expectedList.size(), lines.size(), "Event count mismatch in " + vectorFile.getFileName());

        for (int i = 0; i < expectedList.size(); i++) {
            Map<String, Object> expected = (Map<String, Object>) expectedList.get(i);
            Map<String, Object> actual = YamlSubsetParser.parseObject(lines.get(i));
            assertEquals("1.0", actual.get("schemaVersion"));
            assertNotNull(actual.get("timestamp"));
            assertTrue(String.valueOf(actual.get("timestamp")).endsWith("Z"));

            for (Map.Entry<String, Object> entry : expected.entrySet()) {
                String key = entry.getKey();
                Object expVal = entry.getValue();
                if ("error".equals(key) && expVal instanceof Map<?, ?> errSpec) {
                    Map<String, Object> actualErr = (Map<String, Object>) actual.get("error");
                    assertNotNull(actualErr);
                    assertEquals(errSpec.get("message"), actualErr.get("message"));
                    assertFalse(String.valueOf(actualErr.get("type")).isBlank());
                    assertFalse(String.valueOf(actualErr.get("stacktrace")).isBlank());
                } else if (expVal == null) {
                    assertFalse(actual.containsKey(key), "Expected null/omitted key: " + key);
                } else if (expVal instanceof Map<?, ?> expMap && expMap.isEmpty()) {
                    Object actMap = actual.get(key);
                    assertTrue(actMap == null || (actMap instanceof Map<?, ?> m && m.isEmpty()));
                } else {
                    assertEquals(expVal, actual.get(key), "Mismatch for key " + key + " in " + vectorFile.getFileName());
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void assertYamlLineVector(Path vectorFile, Path outDir) throws Exception {
        Map<String, Object> vector = CompatibilityVectorRunner.executeVector(vectorFile, outDir);
        List<String> actualLines = Files.readAllLines(outDir.resolve("output.log"), StandardCharsets.UTF_8)
                .stream().filter(s -> !s.isBlank()).toList();
        List<Object> expectedLines = (List<Object>) vector.get("expectedLines");
        assertEquals(expectedLines.stream().map(String::valueOf).toList(), actualLines);
    }

    @SuppressWarnings("unchecked")
    private static void assertRollingVector(Path vectorFile, Path outDir) throws Exception {
        Map<String, Object> vector = CompatibilityVectorRunner.executeVector(vectorFile, outDir);
        Map<String, Object> expectedFiles = (Map<String, Object>) vector.get("expectedFiles");
        assertTrue(Files.exists(outDir.resolve(String.valueOf(expectedFiles.get("activeFile")))));
        for (Object name : (List<Object>) expectedFiles.get("expectedBackupFiles")) {
            assertTrue(Files.exists(outDir.resolve(String.valueOf(name))), "Missing backup: " + name);
        }
        for (Object name : (List<Object>) expectedFiles.get("forbiddenBackupFiles")) {
            assertFalse(Files.exists(outDir.resolve(String.valueOf(name))), "Forbidden backup: " + name);
        }
        int totalLines = Files.readAllLines(outDir.resolve(String.valueOf(expectedFiles.get("activeFile"))), StandardCharsets.UTF_8).size();
        for (Object name : (List<Object>) expectedFiles.get("expectedBackupFiles")) {
            totalLines += Files.readAllLines(outDir.resolve(String.valueOf(name)), StandardCharsets.UTF_8).size();
        }
        assertEquals(((Number) expectedFiles.get("totalExpectedEvents")).intValue(), totalLines);
    }
}
