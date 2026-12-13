package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.readingshelf.Application;
import com.readingshelf.Main;
import com.readingshelf.StartupException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * FR-09 / FR-11 / NFR-02 / NFR-03 startup failures against the real application: occupied port,
 * the F-01 ordering (same port exits 2, different port exits 4), bad storage, and the loopback-only
 * bind. Every failure must leave the data file bytes untouched and the port released. Uses
 * ephemeral free ports and temp directories only, never 8080 or the real data location.
 */
class StartupFailureIntegrationTest {

    @TempDir Path dir;

    private Path dataFile() {
        return dir.resolve("books.dat");
    }

    /** A currently free loopback port (small race window before it is reused is acceptable). */
    static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return s.getLocalPort();
        }
    }

    static boolean portIsBindable(int port) {
        try (ServerSocket s = new ServerSocket()) {
            s.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 1);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static StartupException startFails(Path file, int port) {
        return assertThrows(StartupException.class, () -> TestApp.startOnPort(file, port).close());
    }

    // ---- occupied port ----

    @Test
    void occupiedPort_exits2_namesPort_andLeavesNoDataFile() throws Exception {
        try (ServerSocket blocker = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            int port = blocker.getLocalPort();
            StartupException e = startFails(dataFile(), port);
            assertEquals(Application.EXIT_PORT, e.exitCode());
            assertTrue(e.getMessage().contains(String.valueOf(port)), e.getMessage());
            assertFalse(Files.exists(dataFile()), "no data file may be created on a port failure");
        }
    }

    @Test
    void sameFileAndSamePort_exits2NotIn_use_andBytesUnchanged_whileDifferentPortExits4() throws Exception {
        try (TestApp running = TestApp.start(dataFile())) {
            assertEquals(303, running.addBook("Stay Put", "Author", "READING").status());
            byte[] before = Files.readAllBytes(dataFile());

            // F-01: the port is bound first, so a clash on the same port reports the port (2).
            StartupException samePort = startFails(dataFile(), running.port());
            assertEquals(Application.EXIT_PORT, samePort.exitCode());
            assertTrue(samePort.getMessage().contains(String.valueOf(running.port())));
            assertArrayEquals(before, Files.readAllBytes(dataFile()));

            // A different, free port gets past the bind and then meets the instance lock (4).
            int other = freePort();
            StartupException otherPort = startFails(dataFile(), other);
            assertEquals(Application.EXIT_IN_USE, otherPort.exitCode());
            assertTrue(otherPort.getMessage().contains("in use"), otherPort.getMessage());
            assertArrayEquals(before, Files.readAllBytes(dataFile()));
            assertTrue(portIsBindable(other), "port must be released after the lock failure");

            // The first instance is unaffected.
            assertEquals(1, running.get("/").rows().size());
        }
    }

    // ---- bad storage ----

    static List<Arguments> corruptFiles() {
        String h = "READING-SHELF-DATA v1\n";
        return List.of(
                Arguments.of("empty file", new byte[0]),
                Arguments.of("garbage text", "not a shelf file\n".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("header without final LF", "READING-SHELF-DATA v1".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("CRLF line endings",
                        "READING-SHELF-DATA v1\r\n1\tREADING\tA\tB\r\n".getBytes(StandardCharsets.UTF_8)),
                Arguments.of("invalid UTF-8", concat(h.getBytes(StandardCharsets.UTF_8), new byte[] {(byte) 0xFF, '\n'})),
                Arguments.of("wrong field count", (h + "1\tREADING\tOnlyTitle\n").getBytes(StandardCharsets.UTF_8)),
                Arguments.of("unknown status", (h + "1\tSKIMMING\tT\tA\n").getBytes(StandardCharsets.UTF_8)),
                Arguments.of("duplicate ids",
                        (h + "1\tREADING\tT1\tA\n1\tREADING\tT2\tA\n").getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("corruptFiles")
    void corruptDataFile_exits1_bytesUnchanged_portReleased(String label, byte[] content) throws Exception {
        Files.write(dataFile(), content);
        int port = freePort();
        StartupException e = startFails(dataFile(), port);
        assertEquals(Application.EXIT_STORAGE, e.exitCode(), label);
        assertTrue(e.getMessage().contains("left untouched"), e.getMessage());
        assertArrayEquals(content, Files.readAllBytes(dataFile()), label + ": file must be untouched");
        assertTrue(portIsBindable(port), label + ": port must be released after a storage failure");
    }

    @Test
    void parentOfDataFileIsARegularFile_exits1_andFileUntouched() throws Exception {
        Path parentFile = dir.resolve("not-a-directory");
        byte[] content = "plain file".getBytes(StandardCharsets.UTF_8);
        Files.write(parentFile, content);
        int port = freePort();
        StartupException e = startFails(parentFile.resolve("books.dat"), port);
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertArrayEquals(content, Files.readAllBytes(parentFile));
        assertTrue(Files.isRegularFile(parentFile));
        assertTrue(portIsBindable(port));
    }

    @Test
    void dataPathIsADirectory_exits1_andDirectoryUntouched() throws Exception {
        Files.createDirectory(dataFile());
        int port = freePort();
        StartupException e = startFails(dataFile(), port);
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertTrue(Files.isDirectory(dataFile()));
        try (var children = Files.list(dataFile())) {
            assertEquals(0, children.count());
        }
        assertTrue(portIsBindable(port));
    }

    @Test
    void missingDataFile_isNotAnError_startsEmptyAndCreatesNothing() throws Exception {
        try (TestApp app = TestApp.start(dataFile())) {
            assertEquals(200, app.get("/").status());
            assertTrue(app.get("/").rows().isEmpty());
        }
        assertFalse(Files.exists(dataFile()));
    }

    // ---- loopback only (NFR-02) ----

    @Test
    void server_isNotReachableOnNonLoopbackAddress() throws Exception {
        InetAddress external = firstNonLoopbackIPv4();
        assumeTrue(external != null, "no non-loopback IPv4 address on this host; skipping");
        try (TestApp app = TestApp.start(dataFile())) {
            assertEquals(200, app.get("/").status(), "reachable on loopback");
            try (Socket s = new Socket()) {
                assertThrows(
                        IOException.class,
                        () -> s.connect(new InetSocketAddress(external, app.port()), 2000),
                        "must refuse connections on " + "the host's non-loopback address");
            }
        }
    }

    private static InetAddress firstNonLoopbackIPv4() throws IOException {
        for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!nic.isUp() || nic.isLoopback()) {
                continue;
            }
            for (InetAddress a : Collections.list(nic.getInetAddresses())) {
                if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                    return a;
                }
            }
        }
        return null;
    }

    // ---- cross-process instance lock ----

    /** Real child JVM running {@link Main}; proves the lock and the port conflict across processes. */
    @Nested
    class CrossProcess {

        private static final String READY = "Reading Shelf running at";

        @TempDir Path childDir;

        private Process child;
        private final List<String> output = Collections.synchronizedList(new ArrayList<>());

        @AfterEach
        void killChild() throws InterruptedException {
            if (child != null) {
                child.destroyForcibly();
                child.waitFor(10, TimeUnit.SECONDS);
            }
        }

        private Path childData() {
            return childDir.resolve("books.dat");
        }

        /** Starts the child on {@code port} and returns once it prints the readiness line. */
        private void startChild(int port) throws Exception {
            String classes = classesLocation();
            assumeTrue(classes != null, "cannot locate compiled classes for the child JVM; skipping");
            Path java = Path.of(System.getProperty("java.home"), "bin", "java");
            ProcessBuilder pb = new ProcessBuilder(
                    java.toString(),
                    "-Dshelf.port=" + port,
                    "-Dshelf.data=" + childData(),
                    "-cp", classes,
                    Main.class.getName());
            pb.redirectErrorStream(true);
            child = pb.start();
            CountDownLatch ready = new CountDownLatch(1);
            Thread drain = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        output.add(line);
                        if (line.contains(READY)) {
                            ready.countDown();
                        }
                    }
                } catch (IOException ignored) {
                    // stream closes when the child dies
                }
            }, "child-output-drain");
            drain.setDaemon(true);
            drain.start();
            assertTrue(ready.await(20, TimeUnit.SECONDS), "child did not become ready; output: " + output);
        }

        private String classesLocation() {
            try {
                var src = Main.class.getProtectionDomain().getCodeSource();
                if (src == null) {
                    return null;
                }
                Path p = Path.of(src.getLocation().toURI());
                return Files.exists(p) ? p.toString() : null;
            } catch (URISyntaxException | RuntimeException e) {
                return null;
            }
        }

        @Test
        void otherProcessHoldsFile_differentPort_exits4_bytesUnchanged() throws Exception {
            startChild(freePort());
            // Give the child's data file content to compare against (child writes nothing on its own).
            assertFalse(Files.exists(childData()), "child must not create the data file just by starting");
            int port = freePort();
            StartupException e = startFails(childData(), port);
            assertEquals(Application.EXIT_IN_USE, e.exitCode(), e.getMessage());
            assertFalse(Files.exists(childData()), "a refused instance must not create the data file");
            assertTrue(portIsBindable(port));
        }

        @Test
        void otherProcessHoldsPort_exits2() throws Exception {
            int port = freePort();
            startChild(port);
            StartupException e = startFails(dir.resolve("other.dat"), port);
            assertEquals(Application.EXIT_PORT, e.exitCode(), e.getMessage());
            assertTrue(e.getMessage().contains(String.valueOf(port)));
            assertFalse(Files.exists(dir.resolve("other.dat")));
        }

        @Test
        void afterOtherProcessIsKilled_lockIsReleased_andFileCanBeUsed() throws Exception {
            startChild(freePort());
            StartupException blocked = startFails(childData(), freePort());
            assertEquals(Application.EXIT_IN_USE, blocked.exitCode());

            child.destroyForcibly();
            assertTrue(child.waitFor(10, TimeUnit.SECONDS), "child did not exit after kill");

            // The OS drops the lock when the process dies; allow a bounded moment for that.
            TestApp app = null;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            StartupException last = null;
            while (app == null) {
                try {
                    app = TestApp.start(childData());
                } catch (StartupException e) {
                    last = e;
                    if (System.nanoTime() > deadline) {
                        throw new AssertionError("lock still held 5 s after kill: " + e.getMessage(), e);
                    }
                    Thread.sleep(100);
                }
            }
            try (TestApp started = app) {
                assertEquals(200, started.get("/").status());
                assertEquals(303, started.addBook("Post Crash", "Author", "TO_READ").status());
            }
            assertTrue(last == null || last.exitCode() == Application.EXIT_IN_USE);
        }
    }
}
