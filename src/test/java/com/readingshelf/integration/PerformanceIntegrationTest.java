package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import com.readingshelf.integration.TestApp.Resp;
import com.readingshelf.storage.BookFileCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;

/**
 * NFR-05: with 1,000 books on the shelf, loading the dashboard, adding a book and changing a status
 * each complete in under 1,000 ms. The books are written straight to the temp data file with the
 * production codec (not 1,000 HTTP adds) so the app loads them at startup. Each action gets one
 * untimed warm-up call (JIT, connection and class loading), then the best of three timed samples is
 * asserted; all samples are printed. Timings are machine-dependent; the bound is the requirement's.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PerformanceIntegrationTest {

    private static final int SEEDED = 1000;
    private static final long LIMIT_MS = 1000;
    private static final int SAMPLES = 3;

    @TempDir
    static Path tmp;

    private TestApp app;
    private int rowsNow;
    private int titleCounter;

    @BeforeAll
    void startWithSeededShelf() throws Exception {
        Path data = tmp.resolve("big").resolve("books.dat");
        Files.createDirectories(data.getParent());
        Files.write(data, BookFileCodec.encode(seed(SEEDED)));
        app = TestApp.start(data);
        rowsNow = SEEDED;
    }

    @AfterAll
    void stopApp() {
        if (app != null) {
            app.close();
        }
    }

    private static List<Book> seed(int n) {
        ReadingStatus[] statuses = ReadingStatus.values();
        List<Book> books = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            books.add(new Book(i, String.format("Seed Book %04d", i), String.format("Seed Author %04d", i),
                    statuses[i % statuses.length]));
        }
        return books;
    }

    /** One untimed warm-up, then best of {@link #SAMPLES} timed runs; prints every sample. */
    private static long bestOf(String label, Callable<Resp> action, int expectedStatus) throws Exception {
        assertEquals(expectedStatus, action.call().status(), label + " warm-up status");
        long best = Long.MAX_VALUE;
        StringBuilder samples = new StringBuilder();
        for (int i = 0; i < SAMPLES; i++) {
            long start = System.nanoTime();
            Resp r = action.call();
            long ms = (System.nanoTime() - start) / 1_000_000;
            assertEquals(expectedStatus, r.status(), label + " status");
            samples.append(i == 0 ? "" : ", ").append(ms).append(" ms");
            best = Math.min(best, ms);
        }
        System.out.println("[NFR-05 timing] " + label + " at 1,000+ books: samples = " + samples
                + "; best = " + best + " ms (limit " + LIMIT_MS + " ms)");
        return best;
    }

    @Test
    @Order(1)
    void seededShelfIsLoadedAndRendered() throws Exception {
        Resp page = app.get("/");
        assertEquals(200, page.status());
        assertEquals(SEEDED, page.rows().size());
        assertEquals("Seed Book 0001", page.rows().get(0).title());
        assertEquals("Seed Book 1000", page.rows().get(SEEDED - 1).title());
    }

    @Test
    @Order(2)
    void dashboardLoadUnderOneSecond() throws Exception {
        long best = bestOf("dashboard load", () -> app.get("/"), 200);
        assertTrue(best < LIMIT_MS, "dashboard best sample " + best + " ms");
        assertEquals(rowsNow, app.get("/").rows().size());
    }

    @Test
    @Order(3)
    void addBookUnderOneSecond() throws Exception {
        long best = bestOf("add book", () -> {
            Resp r = app.addBook("Timed Add " + (++titleCounter), "Timed Author", "TO_READ");
            if (r.status() == 303) {
                rowsNow++;
            }
            return r;
        }, 303);
        assertTrue(best < LIMIT_MS, "add best sample " + best + " ms");
        assertEquals(rowsNow, app.get("/").rows().size());
        assertEquals(SEEDED + 1 + SAMPLES, rowsNow);
    }

    @Test
    @Order(4)
    void statusUpdateUnderOneSecond() throws Exception {
        String[] cycle = {"READING", "FINISHED", "TO_READ"};
        int[] step = {0};
        // Each call changes the status (never a no-op), so every call performs a real full rewrite.
        long best = bestOf("status update", () -> app.updateStatus(500, cycle[step[0]++ % cycle.length]), 303);
        assertTrue(best < LIMIT_MS, "status update best sample " + best + " ms");
        assertEquals(rowsNow, app.get("/").rows().size());
    }

    @Test
    @Order(5)
    void twentyBookHttpSmokeOnFreshApp() throws Exception {
        Path data = tmp.resolve("small").resolve("books.dat");
        Files.createDirectories(data.getParent());
        try (TestApp small = TestApp.start(data)) {
            int before = small.get("/").rows().size();
            for (int i = 1; i <= 20; i++) {
                assertEquals(303, small.addBook("Smoke Book " + i, "Smoke Author " + i, "READING").status());
            }
            Resp page = small.get("/");
            assertEquals(before + 20, page.rows().size());
            assertTrue(Files.size(data) > 0, "data file written");
        }
    }

    @Test
    @Order(6)
    void seededAppUsesTempDataFile() {
        assertTrue(app.dataFile().startsWith(tmp.toAbsolutePath().normalize()));
    }
}
