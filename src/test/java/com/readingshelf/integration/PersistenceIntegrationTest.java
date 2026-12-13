package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.integration.TestApp.Resp;
import com.readingshelf.integration.TestApp.Row;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * FR-08 / NFR-03 end to end: data written through the HTTP API survives closing and restarting the
 * real application on the same temp data file. Each restart costs about 2 s (server drain), so each
 * scenario uses as few restarts as it can.
 */
class PersistenceIntegrationTest {

    @TempDir Path dir;

    private Path dataFile() {
        return dir.resolve("books.dat");
    }

    private static void add(TestApp app, String title, String author, String status) throws Exception {
        Resp r = app.addBook(title, author, status);
        assertEquals(303, r.status(), "add failed for " + title);
    }

    @Test
    void freshStart_createsNoDataFileUntilFirstAdd_thenFileExists() throws Exception {
        try (TestApp app = TestApp.start(dataFile())) {
            assertEquals(200, app.get("/").status());
            assertTrue(app.get("/").rows().isEmpty());
            assertFalse(Files.exists(dataFile()), "load must not create books.dat");
            add(app, "First", "Author", "TO_READ");
            assertTrue(Files.isRegularFile(dataFile()));
        }
    }

    @Test
    void booksOrderIdsAndStatuses_surviveRestart() throws Exception {
        List<Row> before;
        try (TestApp app = TestApp.start(dataFile())) {
            add(app, "Charlie", "Author C", "FINISHED");
            add(app, "Alpha", "Author A", "READING");
            add(app, "Bravo", "Author B", null);
            before = app.get("/").rows();
            assertEquals(3, before.size());
        }
        try (TestApp app = TestApp.start(dataFile())) {
            List<Row> after = app.get("/").rows();
            assertEquals(before, after, "order, ids, text and statuses must match after restart");
            assertEquals("Charlie", after.get(0).title());
            assertEquals("To Read", after.get(2).status());
        }
    }

    @Test
    void statusUpdate_survivesRestart() throws Exception {
        long id;
        try (TestApp app = TestApp.start(dataFile())) {
            add(app, "Updatable", "Author U", "TO_READ");
            id = app.get("/").rowByTitle("Updatable").id();
            assertEquals(303, app.updateStatus(id, "FINISHED").status());
            assertEquals("Finished", app.get("/").rowByTitle("Updatable").status());
        }
        try (TestApp app = TestApp.start(dataFile())) {
            Row row = app.get("/").rowByTitle("Updatable");
            assertEquals(id, row.id());
            assertEquals("Finished", row.status());
        }
    }

    @Test
    void afterRestart_nextIdContinuesAndDuplicatesStillRejected() throws Exception {
        long lastId;
        try (TestApp app = TestApp.start(dataFile())) {
            add(app, "One", "Author", "TO_READ");
            add(app, "Two", "Author", "TO_READ");
            lastId = app.get("/").rowByTitle("Two").id();
        }
        try (TestApp app = TestApp.start(dataFile())) {
            assertEquals(409, app.addBook("  ONE ", "author", "READING").status());
            add(app, "Three", "Author", "TO_READ");
            long newId = app.get("/").rowByTitle("Three").id();
            assertEquals(lastId + 1, newId, "next id must be max existing id + 1");
            assertEquals(3, app.get("/").rows().size());
        }
    }

    @Test
    void specialAndUnicodeText_andRepeatedRestarts_loseNothing() throws Exception {
        String[][] books = {
            {"Café Ünïcode 日本語", "Zoë O'Brien"},
            {"R&D <b>\"quoted\"</b> 100%", "A+B = C; D"},
            {"Tab-free über title", "作者"}
        };
        List<Row> expected;
        try (TestApp app = TestApp.start(dataFile())) {
            for (String[] b : books) {
                add(app, b[0], b[1], "READING");
            }
            expected = app.get("/").rows();
            assertEquals(3, expected.size());
        }
        // Restart twice more without touching the data: still identical, and no leftovers.
        for (int cycle = 0; cycle < 2; cycle++) {
            try (TestApp app = TestApp.start(dataFile())) {
                assertEquals(expected, app.get("/").rows(), "mismatch after restart " + (cycle + 1));
            }
        }
        assertFalse(Files.exists(dir.resolve("books.dat.tmp")), "no tmp file may be left behind");
        byte[] bytes = Files.readAllBytes(dataFile());
        assertNotEquals(0, bytes.length);
        assertEquals('\n', bytes[bytes.length - 1]);
    }
}
