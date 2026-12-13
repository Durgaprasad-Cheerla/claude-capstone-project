package com.readingshelf.integration;

import static com.readingshelf.integration.SecurityIntegrationTest.FORM;
import static com.readingshelf.integration.SecurityIntegrationTest.assertNoLeak;
import static com.readingshelf.integration.SecurityIntegrationTest.assertSecurityHeaders;
import static com.readingshelf.integration.SecurityIntegrationTest.deleteTree;
import static com.readingshelf.integration.SecurityIntegrationTest.formBody;
import static com.readingshelf.integration.SecurityIntegrationTest.raw;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.integration.TestApp.RawResp;
import com.readingshelf.integration.TestApp.Resp;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.FileBookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * End-to-end failure paths: a store whose save fails, routing errors, concurrent duplicate adds, and
 * a leakage sweep over error responses. One app per nested group (close costs about 2 s).
 */
class FailurePathsIntegrationTest {

    /** Real file store whose save can be switched to fail; load and close always delegate. */
    static final class SaveFailingStore implements BookStore {
        private final FileBookStore real;
        private volatile boolean failSave;

        SaveFailingStore(Path file) {
            this.real = new FileBookStore(file);
        }

        void failSave(boolean fail) {
            this.failSave = fail;
        }

        @Override
        public LoadResult load() throws StorageException {
            return real.load();
        }

        @Override
        public void save(List<Book> books) throws StorageException {
            if (failSave) {
                throw new StorageException(StorageException.Kind.UNWRITABLE, "simulated save failure");
            }
            real.save(books);
        }

        @Override
        public void close() {
            real.close();
        }
    }

    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    abstract static class AppGroup {
        Path dir;
        TestApp app;

        TestApp startApp() throws Exception {
            return TestApp.start(dir.resolve("books.dat"));
        }

        @BeforeAll
        void setUp() throws Exception {
            dir = Files.createTempDirectory("shelf-fail");
            app = startApp();
        }

        @AfterAll
        void tearDown() throws IOException {
            try {
                if (app != null) {
                    app.close();
                }
            } finally {
                deleteTree(dir);
            }
        }

        String fileText() throws IOException {
            Path f = app.dataFile();
            return Files.exists(f) ? Files.readString(f, StandardCharsets.UTF_8) : "<none>";
        }

        String hostLine() {
            return "Host: 127.0.0.1:" + app.port();
        }
    }

    @Nested
    class FailingStore extends AppGroup {
        private SaveFailingStore store;

        @Override
        TestApp startApp() throws Exception {
            store = new SaveFailingStore(dir.resolve("books.dat"));
            return TestApp.start(dir.resolve("books.dat"), store);
        }

        @Test
        void failedAdd_is500StorageError_listAndFileUnchanged_thenRecovers() throws Exception {
            assertEquals(303, app.addBook("Kept book", "Kay", "READING").status());
            String listBefore = app.get("/").rows().toString();
            String fileBefore = fileText();

            store.failSave(true);
            try {
                Resp r = app.addBook("Lost book", "Lou", null);
                assertEquals(500, r.status());
                assertTrue(r.body().contains("data-error-code=\"STORAGE_WRITE_FAILED\""));
                assertTrue(r.body().contains("could not be saved"));
                assertTrue(r.body().contains("Lost book"), "form should be repopulated");
                assertSecurityHeaders(r);
                assertNoLeak(r.body(), dir);
                assertTrue(!r.body().contains("simulated"), "store message must not leak");

                assertEquals(listBefore, app.get("/").rows().toString());
                assertNull(app.get("/").rowByTitle("Lost book"));
                assertEquals(fileBefore, fileText());
            } finally {
                store.failSave(false);
            }

            assertEquals(303, app.addBook("Lost book", "Lou", null).status());
            assertNotNull(app.get("/").rowByTitle("Lost book"));
        }

        @Test
        void failedStatusUpdate_is500StorageError_statusUnchanged() throws Exception {
            assertEquals(303, app.addBook("Status target", "Sid", "TO_READ").status());
            long id = app.get("/").rowByTitle("Status target").id();
            String listBefore = app.get("/").rows().toString();
            String fileBefore = fileText();

            store.failSave(true);
            try {
                Resp r = app.updateStatus(id, "FINISHED");
                assertEquals(500, r.status());
                assertTrue(r.body().contains("data-error-code=\"STORAGE_WRITE_FAILED\""));
                assertSecurityHeaders(r);
                assertEquals(listBefore, app.get("/").rows().toString());
                assertEquals(fileBefore, fileText());
            } finally {
                store.failSave(false);
            }
            assertEquals(303, app.updateStatus(id, "FINISHED").status());
        }

        @Test
        void readsKeepWorking_whileSavesFail() throws Exception {
            store.failSave(true);
            try {
                assertEquals(200, app.get("/").status());
            } finally {
                store.failSave(false);
            }
        }
    }

    @Nested
    class RoutingErrors extends AppGroup {

        private RawResp send(String method, String path, byte[] body) throws IOException {
            List<String> lines = new ArrayList<>(List.of(hostLine()));
            if (body != null) {
                lines.add(FORM);
            }
            return app.rawExchange(raw(method, path, lines, body));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/nope", "/Books", "/books/", "/books/1", "/books//status", "/books/1/status/",
                "/books/1/other", "/index.html", "/favicon.ico"})
        void unknownPath_is404RouteNotFound(String path) throws Exception {
            RawResp r = send("GET", path, null);
            assertEquals(404, r.status(), path);
            assertTrue(r.body().contains("data-error-code=\"ROUTE_NOT_FOUND\""), path);
            assertSecurityHeaders(r);
        }

        @Test
        void getOnBooks_is405AllowPost() throws Exception {
            RawResp r = send("GET", "/books", null);
            assertEquals(405, r.status());
            assertEquals("POST", r.header("Allow"));
            assertTrue(r.body().contains("data-error-code=\"METHOD_NOT_ALLOWED\""));
        }

        @Test
        void postOnRoot_is405AllowGet() throws Exception {
            RawResp r = send("POST", "/", formBody("x", "y"));
            assertEquals(405, r.status());
            assertEquals("GET", r.header("Allow"));
        }

        @Test
        void getOnStatusPath_is405AllowPost() throws Exception {
            RawResp r = send("GET", "/books/1/status", null);
            assertEquals(405, r.status());
            assertEquals("POST", r.header("Allow"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"PUT", "DELETE", "PATCH"})
        void otherMethods_are405(String method) throws Exception {
            assertEquals(405, send(method, "/", null).status(), method);
            assertEquals(405, send(method, "/books", null).status(), method);
        }

        @ParameterizedTest
        @ValueSource(strings = {"abc", "0", "-1", "+1", "1.5", "99999999999999999999", "9223372036854775808"})
        void unusableBookId_is404BookNotFound(String id) throws Exception {
            String before = fileText();
            RawResp r = send("POST", "/books/" + id + "/status", "status=FINISHED".getBytes(StandardCharsets.UTF_8));
            assertEquals(404, r.status(), id);
            assertTrue(r.body().contains("data-error-code=\"BOOK_NOT_FOUND\""), id);
            assertSecurityHeaders(r);
            assertEquals(before, fileText());
        }
    }

    @Nested
    class Concurrency extends AppGroup {

        private <T> List<T> runTogether(int n, Callable<T> task) throws Exception {
            ExecutorService pool = Executors.newFixedThreadPool(n);
            try {
                CountDownLatch go = new CountDownLatch(1);
                List<Future<T>> futures = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    futures.add(pool.submit(() -> {
                        go.await();
                        return task.call();
                    }));
                }
                go.countDown();
                List<T> out = new ArrayList<>();
                for (Future<T> f : futures) {
                    out.add(f.get(30, TimeUnit.SECONDS));
                }
                return out;
            } finally {
                pool.shutdownNow();
            }
        }

        @Test
        void identicalConcurrentPosts_createExactlyOneBook() throws Exception {
            List<Integer> statuses = runTogether(12, () -> app.addBook("Race title", "Race author", null).status());
            assertEquals(1, statuses.stream().filter(s -> s == 303).count(), statuses.toString());
            assertEquals(11, statuses.stream().filter(s -> s == 409).count(), statuses.toString());
            long rows = app.get("/").rows().stream().filter(r -> r.title().equals("Race title")).count();
            assertEquals(1, rows);
            String text = fileText();
            assertEquals(1, text.split(java.util.regex.Pattern.quote("Race+title"), -1).length - 1, "stored exactly once");
        }

        @Test
        void concurrentDistinctPosts_allStoredWithUniqueIds() throws Exception {
            int n = 16;
            java.util.concurrent.atomic.AtomicInteger counter = new java.util.concurrent.atomic.AtomicInteger();
            List<Integer> statuses = runTogether(n, () -> app.addBook("Distinct " + counter.incrementAndGet(), "Dee", null).status());
            assertTrue(statuses.stream().allMatch(s -> s == 303), statuses.toString());
            Set<Long> ids = new HashSet<>();
            long distinctRows = app.get("/").rows().stream()
                    .filter(r -> r.title().startsWith("Distinct "))
                    .peek(r -> ids.add(r.id()))
                    .count();
            assertEquals(n, distinctRows);
            assertEquals(n, ids.size());
        }
    }

    @Nested
    class LeakageSweep extends AppGroup {

        @Test
        void everyErrorResponse_hasSecurityHeadersAndNoTraceOrPath() throws Exception {
            String h = hostLine();
            List<byte[]> requests = new ArrayList<>();
            requests.add(raw("GET", "/nope", List.of(h), null));
            requests.add(raw("GET", "/books", List.of(h), null));
            requests.add(raw("POST", "/", List.of(h, FORM), formBody("x", "y")));
            requests.add(raw("GET", "/", List.of("Host: evil.example"), null));
            requests.add(raw("POST", "/books", List.of(h, FORM, "Origin: null"), formBody("x", "y")));
            requests.add(raw("POST", "/books", List.of(h, "Content-Type: text/plain"), formBody("x", "y")));
            requests.add(raw("POST", "/books", List.of(h, FORM), "title=%zz&author=a".getBytes(StandardCharsets.UTF_8)));
            requests.add(raw("POST", "/books", List.of(h, FORM), "title=a%00b&author=a".getBytes(StandardCharsets.UTF_8)));
            requests.add(raw("POST", "/books", List.of(h, FORM), "title=&author=".getBytes(StandardCharsets.UTF_8)));
            requests.add(raw("POST", "/books/99999999999999999999/status", List.of(h, FORM),
                    "status=READING".getBytes(StandardCharsets.UTF_8)));
            requests.add(raw("POST", "/books/777/status", List.of(h, FORM), "status=READING".getBytes(StandardCharsets.UTF_8)));
            requests.add(raw("POST", "/books", List.of(h, FORM), new byte[16 * 1024 + 1]));

            for (byte[] request : requests) {
                RawResp r = app.rawExchange(request);
                String firstLine = new String(request, StandardCharsets.ISO_8859_1).split("\r\n")[0];
                assertTrue(r.status() >= 400, firstLine + " -> " + r.status());
                assertSecurityHeaders(r);
                assertNoLeak(r.body(), dir);
            }
        }
    }
}
