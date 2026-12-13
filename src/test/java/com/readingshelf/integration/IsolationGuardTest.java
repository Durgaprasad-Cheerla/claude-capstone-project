package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.readingshelf.config.AppConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * NFR-06 guard: tests must never touch the real default data location or port 8080. Checks the
 * TestApp guards, that a started app is isolated, that the real data file (if any) is unchanged
 * around a representative scenario (read-only access to the real path), and, by scanning test
 * sources, that no test resolves the real environment configuration or hard-codes port 8080.
 */
class IsolationGuardTest {

    private static final Path REAL_DIR =
            Path.of(System.getProperty("user.home"), ".reading-shelf").toAbsolutePath().normalize();
    private static final Path REAL_FILE = REAL_DIR.resolve("books.dat");

    @TempDir
    Path tmp;

    @Test
    void rejectsNullAndRelativePaths() {
        assertThrows(IllegalArgumentException.class, () -> TestApp.start(null));
        assertThrows(IllegalArgumentException.class, () -> TestApp.start(Path.of("books.dat")));
        assertThrows(IllegalArgumentException.class, () -> TestApp.start(Path.of("relative", "books.dat")));
        assertThrows(IllegalArgumentException.class, () -> TestApp.requireIsolated(null));
    }

    @Test
    void rejectsRealDefaultLocationAndNestedPaths() {
        assertThrows(IllegalArgumentException.class, () -> TestApp.start(REAL_FILE));
        assertThrows(IllegalArgumentException.class,
                () -> TestApp.start(REAL_DIR.resolve("nested").resolve("x.dat")));
        assertThrows(IllegalArgumentException.class, () -> TestApp.start(REAL_DIR.resolve("a/../books.dat")));
        assertThrows(IllegalArgumentException.class, () -> TestApp.startOnPort(REAL_FILE, 0));
    }

    @Test
    void rejectsPort8080() {
        assertThrows(IllegalArgumentException.class,
                () -> TestApp.startOnPort(tmp.resolve("books.dat"), AppConfig.DEFAULT_PORT));
        assertEquals(tmp.resolve("books.dat").toAbsolutePath().normalize(),
                TestApp.requireIsolated(tmp.resolve("books.dat")));
    }

    @Test
    void startedAppUsesEphemeralPortAndTempFile() throws Exception {
        Path data = tmp.resolve("books.dat");
        try (TestApp app = TestApp.start(data)) {
            assertTrue(app.port() > 0);
            assertNotEquals(AppConfig.DEFAULT_PORT, app.port());
            assertTrue(app.dataFile().startsWith(tmp.toAbsolutePath().normalize()));
            assertFalse(app.dataFile().startsWith(REAL_DIR));
        }
    }

    @Test
    void realDataLocationIsUnchangedAroundARepresentativeScenario() throws Exception {
        Snapshot before = Snapshot.take();
        try (TestApp app = TestApp.start(tmp.resolve("books.dat"))) {
            assertEquals(303, app.addBook("Isolation Probe", "Probe Author", "READING").status());
            assertEquals(200, app.get("/").status());
            assertEquals(303, app.updateStatus(1, "FINISHED").status());
        }
        assertEquals(before, Snapshot.take(), "real default data location changed during the scenario");
    }

    @Test
    void noTestSourceUsesEnvironmentConfigOrHardCodedPort8080() throws IOException {
        Path root = Path.of(System.getProperty("user.dir"), "src", "test", "java");
        assumeTrue(Files.isDirectory(root), "test sources not found from user.dir; scan skipped");
        // Built from pieces so this file does not match its own scan.
        Pattern env = Pattern.compile("fromEnvironment" + "\\(");
        Pattern port = Pattern.compile("new\\s+AppConfig\\(\\s*" + "8080");
        List<String> offenders = new ArrayList<>();
        List<Path> sources;
        try (Stream<Path> files = Files.walk(root)) {
            sources = files.filter(p -> p.toString().endsWith(".java")).toList();
        }
        for (Path file : sources) {
            String text = Files.readString(file);
            String name = file.getFileName().toString();
            if (!name.equals("AppConfigTest.java") && env.matcher(text).find()) {
                offenders.add(name + " resolves the real environment configuration");
            }
            if (port.matcher(text).find()) {
                offenders.add(name + " hard-codes port 8080");
            }
        }
        assertTrue(offenders.isEmpty(), offenders.toString());
    }

    /** Existence, size, modification time and SHA-256 of the real data file, plus directory existence. */
    private record Snapshot(boolean dirExists, boolean fileExists, long size, long mtime, String sha256) {
        static Snapshot take() throws Exception {
            boolean dir = Files.isDirectory(REAL_DIR);
            if (!Files.isRegularFile(REAL_FILE)) {
                return new Snapshot(dir, false, -1, -1, "");
            }
            byte[] bytes = Files.readAllBytes(REAL_FILE);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new Snapshot(dir, true, bytes.length, Files.getLastModifiedTime(REAL_FILE).toMillis(), hash);
        }
    }
}
