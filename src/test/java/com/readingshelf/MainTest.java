package com.readingshelf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests Main.run only; System.exit is never reached and port 8080 is never used. */
class MainTest {

    @TempDir Path tmp;

    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

    private final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(outBytes, true, StandardCharsets.UTF_8);
    private final PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8);

    private String out() {
        return outBytes.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return errBytes.toString(StandardCharsets.UTF_8);
    }

    private static int freePort() throws IOException {
        try (ServerSocket s = new ServerSocket(0, 0, LOOPBACK)) {
            return s.getLocalPort();
        }
    }

    private static boolean isBindable(int port) {
        try (ServerSocket s = new ServerSocket(port, 0, LOOPBACK)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static Map<String, String> props(int port, Path data) {
        return Map.of("shelf.port", String.valueOf(port), "shelf.data", data.toString());
    }

    private static int status(int port) throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpRequest req =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                        .timeout(Duration.ofSeconds(10))
                        .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void run_success_printsRunningLineAndDataFileOnlyAfterStart_andReturns0() throws Exception {
        Path data = tmp.resolve("books.dat");
        int port = freePort();
        AtomicReference<String> outDuringRun = new AtomicReference<>();
        AtomicReference<Integer> statusDuringRun = new AtomicReference<>();
        int code =
                Main.run(
                        props(port, data),
                        Map.of(),
                        out,
                        err,
                        app -> {
                            outDuringRun.set(out());
                            try {
                                statusDuringRun.set(status(app.port()));
                            } catch (Exception e) {
                                throw new AssertionError(e);
                            }
                        });
        assertEquals(0, code);
        assertEquals(200, statusDuringRun.get());
        String expectedLine = "Reading Shelf running at http://localhost:" + port + "/";
        assertTrue(outDuringRun.get().contains(expectedLine), outDuringRun.get());
        assertTrue(out().contains("Data file: " + data.toAbsolutePath().normalize()), out());
        assertEquals("", err());
        assertTrue(isBindable(port));
    }

    @Test
    void run_closesAppAfterAwaiterReturns_andLockIsReleased() throws Exception {
        Path data = tmp.resolve("books.dat");
        int port = freePort();
        assertEquals(0, Main.run(props(port, data), Map.of(), out, err, app -> {}));
        assertEquals(0, Main.run(props(port, data), Map.of(), out, err, app -> {}));
    }

    @Test
    void run_interruptedAwait_returns0_andClosesApp() throws Exception {
        int port = freePort();
        int code =
                Main.run(
                        props(port, tmp.resolve("books.dat")),
                        Map.of(),
                        out,
                        err,
                        app -> {
                            throw new InterruptedException();
                        });
        assertTrue(Thread.interrupted(), "interrupt flag must be restored");
        assertEquals(0, code);
        assertTrue(isBindable(port));
    }

    @Test
    void run_awaiterFailure_stillClosesApp() throws Exception {
        int port = freePort();
        assertThrows(
                IllegalStateException.class,
                () ->
                        Main.run(
                                props(port, tmp.resolve("books.dat")),
                                Map.of(),
                                out,
                                err,
                                app -> {
                                    throw new IllegalStateException("boom");
                                }));
        assertTrue(isBindable(port));
    }

    @Test
    void run_invalidConfig_exit3_singleLine_nothingStarted() {
        int code =
                Main.run(
                        Map.of("shelf.port", "abc", "shelf.data", tmp.resolve("b.dat").toString()),
                        Map.of(),
                        out,
                        err,
                        app -> {
                            throw new AssertionError("must not start");
                        });
        assertEquals(3, code);
        assertTrue(err().startsWith("Invalid configuration: "), err());
        assertTrue(err().contains("shelf.port"));
        assertEquals(1, err().lines().count());
        assertEquals("", out());
    }

    @Test
    void run_occupiedPort_exit2_singleLine_noStackTrace_noRunningLine() throws Exception {
        try (ServerSocket blocker = new ServerSocket(0, 0, LOOPBACK)) {
            int port = blocker.getLocalPort();
            int code =
                    Main.run(
                            props(port, tmp.resolve("sub").resolve("books.dat")),
                            Map.of(),
                            out,
                            err,
                            app -> {
                                throw new AssertionError("must not start");
                            });
            assertEquals(2, code);
            assertTrue(err().startsWith("Reading Shelf cannot start: Port " + port), err());
            assertEquals(1, err().lines().count());
            assertFalse(err().contains("\tat "));
            assertEquals("", out());
            assertFalse(Files.exists(tmp.resolve("sub")));
        }
    }

    @Test
    void run_corruptFile_exit1_bytesUnchanged_noRunningLine() throws Exception {
        Path data = tmp.resolve("books.dat");
        byte[] bytes = "garbage, not a shelf file\n".getBytes(StandardCharsets.UTF_8);
        Files.write(data, bytes);
        int port = freePort();
        int code =
                Main.run(
                        props(port, data),
                        Map.of(),
                        out,
                        err,
                        app -> {
                            throw new AssertionError("must not start");
                        });
        assertEquals(1, code);
        assertTrue(err().startsWith("Reading Shelf cannot start: "), err());
        assertTrue(err().contains("The data file was left untouched."));
        assertEquals(1, err().lines().count());
        assertEquals("", out());
        assertArrayEquals(bytes, Files.readAllBytes(data));
        assertTrue(isBindable(port));
    }

    @Test
    void run_dataFileInUse_exit4() throws Exception {
        Path data = tmp.resolve("books.dat");
        try (RunningApp first = Application.start(new com.readingshelf.config.AppConfig(0, data))) {
            int port = freePort();
            int code =
                    Main.run(
                            props(port, data),
                            Map.of(),
                            out,
                            err,
                            app -> {
                                throw new AssertionError("must not start");
                            });
            assertEquals(4, code);
            assertTrue(err().startsWith("Reading Shelf cannot start: "), err());
            assertTrue(err().contains("lock file"));
            assertEquals("", out());
            assertEquals(200, status(first.port()));
        }
    }
}
