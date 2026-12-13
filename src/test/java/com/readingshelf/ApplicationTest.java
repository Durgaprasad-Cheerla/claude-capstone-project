package com.readingshelf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.config.AppConfig;
import com.readingshelf.domain.Book;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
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
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Startup order and exit-code mapping. Temp paths and ephemeral ports only; never port 8080. */
class ApplicationTest {

    @TempDir Path tmp;

    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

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

    private static int get(int port) throws Exception {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        HttpRequest req =
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private static class StubStore implements BookStore {
        final AtomicInteger loads = new AtomicInteger();
        final AtomicInteger closes = new AtomicInteger();

        @Override
        public LoadResult load() throws StorageException {
            loads.incrementAndGet();
            return new LoadResult(List.of(), 1);
        }

        @Override
        public void save(List<Book> books) {}

        @Override
        public void close() {
            closes.incrementAndGet();
        }
    }

    @Test
    void exitCodeConstants_matchArchitecture() {
        assertEquals(0, Application.EXIT_OK);
        assertEquals(1, Application.EXIT_STORAGE);
        assertEquals(2, Application.EXIT_PORT);
        assertEquals(3, Application.EXIT_CONFIG);
        assertEquals(4, Application.EXIT_IN_USE);
    }

    @Test
    void startupException_carriesExitCodeMessageAndCause() {
        Throwable cause = new IOException("x");
        StartupException e = new StartupException(2, "msg", cause);
        assertEquals(2, e.exitCode());
        assertEquals("msg", e.getMessage());
        assertSame(cause, e.getCause());
        assertEquals(4, new StartupException(4, "m").exitCode());
    }

    @Test
    void start_onTempFileAndPortZero_returnsBoundPortAndServes() throws Exception {
        Path data = tmp.resolve("data").resolve("books.dat");
        try (RunningApp app = Application.start(new AppConfig(0, data))) {
            assertTrue(app.port() > 0);
            assertNotEquals(8080, app.port());
            assertEquals(data.toAbsolutePath().normalize(), app.dataFile());
            assertEquals(200, get(app.port()));
        }
    }

    @Test
    void start_neverPrints() throws Exception {
        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        try (RunningApp app = Application.start(new AppConfig(0, tmp.resolve("books.dat")))) {
            assertNotNull(app);
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }
        assertEquals(0, out.size());
        assertEquals(0, err.size());
    }

    @Test
    void closeThenRestartOnSameFile_worksInOneJvm() throws Exception {
        Path data = tmp.resolve("books.dat");
        RunningApp first = Application.start(new AppConfig(0, data));
        int firstPort = first.port();
        first.close();
        assertTrue(isBindable(firstPort));
        try (RunningApp second = Application.start(new AppConfig(0, data))) {
            assertEquals(200, get(second.port()));
        }
    }

    @Test
    void close_isIdempotent_andClosesStoreOnce() throws Exception {
        StubStore store = new StubStore();
        RunningApp app = Application.start(new AppConfig(0, tmp.resolve("books.dat")), store);
        app.close();
        app.close();
        assertEquals(1, store.closes.get());
    }

    @Test
    void close_releasesPort_andReleasesAwaitClosed() throws Exception {
        RunningApp app = Application.start(new AppConfig(0, tmp.resolve("books.dat")));
        int port = app.port();
        Thread waiter =
                new Thread(
                        () -> {
                            try {
                                app.awaitClosed();
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                            }
                        });
        waiter.start();
        app.close();
        waiter.join(10_000);
        assertFalse(waiter.isAlive());
        assertTrue(isBindable(port));
    }

    @Test
    void start_withStore_usesTheGivenStore() throws Exception {
        StubStore store = new StubStore();
        try (RunningApp app = Application.start(new AppConfig(0, tmp.resolve("books.dat")), store)) {
            assertEquals(1, store.loads.get());
            assertEquals(200, get(app.port()));
            assertEquals(0, store.closes.get());
        }
        assertEquals(1, store.closes.get());
    }

    @Test
    void occupiedPort_exit2_namesPort_andNoDataFileSideEffects() throws Exception {
        Path dir = tmp.resolve("untouched");
        Path data = dir.resolve("books.dat");
        try (ServerSocket blocker = new ServerSocket(0, 0, LOOPBACK)) {
            int port = blocker.getLocalPort();
            StartupException e =
                    assertThrows(
                            StartupException.class,
                            () -> Application.start(new AppConfig(port, data)));
            assertEquals(Application.EXIT_PORT, e.exitCode());
            assertTrue(e.getMessage().contains(String.valueOf(port)), e.getMessage());
            assertTrue(e.getMessage().contains("SHELF_PORT"));
        }
        assertFalse(Files.exists(dir));
    }

    @Test
    void occupiedPort_closesTheStore() throws Exception {
        StubStore store = new StubStore();
        try (ServerSocket blocker = new ServerSocket(0, 0, LOOPBACK)) {
            int port = blocker.getLocalPort();
            assertThrows(
                    StartupException.class,
                    () -> Application.start(new AppConfig(port, tmp.resolve("b.dat")), store));
        }
        assertEquals(0, store.loads.get());
        assertEquals(1, store.closes.get());
    }

    @Test
    void corruptFile_exit1_bytesUnchanged_portReleased() throws Exception {
        Path data = tmp.resolve("books.dat");
        byte[] bytes = "this is not a valid shelf file\n".getBytes(StandardCharsets.UTF_8);
        Files.write(data, bytes);
        int port = freePort();
        StartupException e =
                assertThrows(
                        StartupException.class, () -> Application.start(new AppConfig(port, data)));
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertTrue(e.getMessage().contains("The data file was left untouched."));
        assertTrue(e.getMessage().contains(data.toAbsolutePath().normalize().toString()));
        assertFalse(e.getMessage().contains("\n"));
        assertArrayEquals(bytes, Files.readAllBytes(data));
        assertTrue(isBindable(port));
    }

    @Test
    void dataPathIsDirectory_exit1() throws Exception {
        Path data = tmp.resolve("books.dat");
        Files.createDirectory(data);
        int port = freePort();
        StartupException e =
                assertThrows(
                        StartupException.class, () -> Application.start(new AppConfig(port, data)));
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertTrue(isBindable(port));
    }

    @Test
    void sameDataFileInUse_exit4_withLockFileMessage_firstKeepsServing() throws Exception {
        Path data = tmp.resolve("books.dat");
        try (RunningApp first = Application.start(new AppConfig(0, data))) {
            int port = freePort();
            StartupException e =
                    assertThrows(
                            StartupException.class,
                            () -> Application.start(new AppConfig(port, data)));
            assertEquals(Application.EXIT_IN_USE, e.exitCode());
            assertTrue(e.getMessage().contains("books.dat.lock"), e.getMessage());
            assertTrue(isBindable(port));
            assertEquals(200, get(first.port()));
        }
    }

    @Test
    void storageFailure_closesServerAndStore_beforeReporting() throws Exception {
        AtomicInteger storeCloses = new AtomicInteger();
        BookStore failing =
                new StubStore() {
                    @Override
                    public LoadResult load() throws StorageException {
                        throw new StorageException(
                                StorageException.Kind.UNWRITABLE, "The data directory is not writable.");
                    }

                    @Override
                    public void close() {
                        storeCloses.incrementAndGet();
                    }
                };
        int port = freePort();
        StartupException e =
                assertThrows(
                        StartupException.class,
                        () -> Application.start(new AppConfig(port, tmp.resolve("b.dat")), failing));
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertTrue(e.getMessage().startsWith("The data directory is not writable."));
        assertEquals(1, storeCloses.get());
        assertTrue(isBindable(port));
    }

    @Test
    void unexpectedRuntimeException_exit1_namesClass_closesServerAndStore() throws Exception {
        AtomicInteger storeCloses = new AtomicInteger();
        BookStore exploding =
                new StubStore() {
                    @Override
                    public LoadResult load() {
                        throw new IllegalStateException("secret-detail");
                    }

                    @Override
                    public void close() {
                        storeCloses.incrementAndGet();
                    }
                };
        int port = freePort();
        StartupException e =
                assertThrows(
                        StartupException.class,
                        () ->
                                Application.start(
                                        new AppConfig(port, tmp.resolve("b.dat")), exploding));
        assertEquals(Application.EXIT_STORAGE, e.exitCode());
        assertEquals("Startup failed: IllegalStateException", e.getMessage());
        assertEquals(1, storeCloses.get());
        assertTrue(isBindable(port));
    }
}
