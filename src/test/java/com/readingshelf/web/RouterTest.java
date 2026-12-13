package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import com.readingshelf.service.BookService;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Router and handlers over a real BookService and hand-written stores. No sockets. */
class RouterTest {

    private static final int PORT = 8080;
    private static final String HOST = "localhost:" + PORT;
    private static final String FORM = "application/x-www-form-urlencoded";

    // ---- hand-written stubs ----

    private static class InMemoryStore implements BookStore {
        int saveCount;

        @Override
        public LoadResult load() {
            throw new UnsupportedOperationException("router must not call load");
        }

        @Override
        public synchronized void save(List<Book> books) throws StorageException {
            saveCount++;
        }

        @Override
        public void close() {
            throw new AssertionError("router must never close the store");
        }
    }

    private static final class FailingStore extends InMemoryStore {
        volatile boolean failing;

        @Override
        public synchronized void save(List<Book> books) throws StorageException {
            if (failing) {
                throw new StorageException(StorageException.Kind.UNWRITABLE, "disk full");
            }
            super.save(books);
        }
    }

    private static final class ExplodingStore extends InMemoryStore {
        volatile boolean armed;

        @Override
        public synchronized void save(List<Book> books) throws StorageException {
            if (armed) {
                throw new RuntimeException("secret-detail");
            }
            super.save(books);
        }
    }

    /** A body that must never be read: any read fails the test. */
    private static final class UnreadableBody extends InputStream {
        @Override
        public int read() {
            throw new AssertionError("body must not be read");
        }

        @Override
        public int read(byte[] b, int off, int len) {
            throw new AssertionError("body must not be read");
        }
    }

    private InMemoryStore store;
    private BookService service;
    private Router router;

    private static BookService serviceOver(BookStore s) {
        return new BookService(new LoadResult(List.of(), 1), s);
    }

    @BeforeEach
    void setUp() {
        store = new InMemoryStore();
        service = serviceOver(store);
        router = new Router(new RequestGuard(PORT), service);
    }

    // ---- request builders ----

    private static Map<String, List<String>> headers(String host, String... more) {
        Map<String, List<String>> h = new LinkedHashMap<>();
        if (host != null) {
            h.put("Host", List.of(host));
        }
        for (int i = 0; i < more.length; i += 2) {
            h.put(more[i], List.of(more[i + 1]));
        }
        return h;
    }

    private static WebRequest get(String path, String query) {
        return new WebRequest("GET", path, query, headers(HOST), -1, new ByteArrayInputStream(new byte[0]));
    }

    private static WebRequest postBytes(String path, byte[] body, InputStream stream, long declared) {
        InputStream s = stream != null ? stream : new ByteArrayInputStream(body);
        return new WebRequest("POST", path, null, headers(HOST, "Content-Type", FORM), declared, s);
    }

    private static WebRequest post(String path, String body) {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        return postBytes(path, b, null, b.length);
    }

    private static WebRequest postUnreadable(String path) {
        return postBytes(path, null, new UnreadableBody(), -1);
    }

    private static String form(String... kv) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < kv.length; i += 2) {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(kv[i], StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(kv[i + 1], StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static String text(WebResponse r) {
        return new String(r.body(), StandardCharsets.UTF_8);
    }

    private static void assertSecurityHeaders(WebResponse r) {
        assertEquals(HttpErrorMapping.CONTENT_SECURITY_POLICY, r.headers().get("Content-Security-Policy"));
        assertEquals("nosniff", r.headers().get("X-Content-Type-Options"));
        assertEquals("no-store", r.headers().get("Cache-Control"));
    }

    private static void assertError(WebResponse r, int status, String code) {
        assertEquals(status, r.status());
        assertTrue(text(r).contains("data-error-code=\"" + code + "\""), code + " expected in: " + text(r));
        assertSecurityHeaders(r);
    }

    private static void assertRedirect(WebResponse r, String location) {
        assertEquals(303, r.status());
        assertEquals(location, r.headers().get("Location"));
        assertEquals(0, r.body().length);
        assertSecurityHeaders(r);
    }

    private static void assertBlankAddForm(WebResponse r) {
        String html = text(r);
        assertTrue(html.contains("id=\"title\" maxlength=\"200\" value=\"\""), html);
        assertTrue(html.contains("id=\"author\" maxlength=\"200\" value=\"\""), html);
    }

    private void seed(String title, String author, ReadingStatus status) {
        assertTrue(service.addBook(title, author, status.name()).isSuccess());
    }

    private List<String> titles() {
        List<String> out = new ArrayList<>();
        for (Book b : service.list()) {
            out.add(b.title());
        }
        return out;
    }

    // ---- GET / dashboard [FR-06, FR-10] ----

    @Test
    void getDashboardReturnsHtmlWithSecurityHeadersAndEmptyState() {
        // Trace: FR-06 (empty state), NFR-02 (security headers on every response)
        WebResponse r = router.handle(get("/", null));
        assertEquals(200, r.status());
        assertEquals("text/html; charset=utf-8", r.headers().get("Content-Type"));
        assertSecurityHeaders(r);
        assertTrue(text(r).contains("id=\"empty-state\""));
        assertFalse(text(r).contains("data-flash="));
    }

    @Test
    void getDashboardListsBooksInInsertionOrder() {
        // Trace: FR-06
        seed("Zebra", "Z", ReadingStatus.TO_READ);
        seed("Apple", "A", ReadingStatus.READING);
        String html = text(router.handle(get("/", null)));
        assertTrue(html.indexOf("Zebra") < html.indexOf("Apple"));
        assertFalse(html.contains("id=\"empty-state\""));
    }

    @ParameterizedTest
    @CsvSource({"msg=added,added", "msg=updated,updated", "x=1&msg=updated,updated", "msg=added&msg=updated,added"})
    void getDashboardShowsAllowListedFlash(String query, String flash) {
        // Trace: FR-10 (flash allow-list, first occurrence wins)
        WebResponse r = router.handle(get("/", query));
        assertEquals(200, r.status());
        assertTrue(text(r).contains("data-flash=\"" + flash + "\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"msg=evil", "msg=ADDED", "msg=%61dded", "msg=added%20", "msg", "msg=", "Msg=added",
            "msg=evil&msg=added", "=msg=added", "msg=<script>"})
    void getDashboardIgnoresUnknownOrEncodedFlash(String query) {
        // Trace: FR-10 (no percent-decoding, unknown values ignored)
        WebResponse r = router.handle(get("/", query));
        assertEquals(200, r.status());
        assertFalse(text(r).contains("data-flash="));
        assertFalse(text(r).contains("<script>"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "&&&", "=", "%", "%zz&msg", "a=b=c&&", "&msg=updated"})
    void getDashboardMalformedQueryNeverErrors(String query) {
        // Trace: FR-06, FR-10
        WebResponse r = router.handle(get("/", query));
        assertEquals(200, r.status());
        assertSecurityHeaders(r);
    }

    // ---- POST /books [FR-01..FR-05, FR-10] ----

    @Test
    void addValidBookRedirectsAndStoresInOrder() {
        // Trace: FR-01, FR-06
        WebResponse r1 = router.handle(post("/books", form("title", "B", "author", "X", "status", "READING")));
        assertRedirect(r1, "/?msg=added");
        assertRedirect(router.handle(post("/books", form("title", "A", "author", "Y", "status", "FINISHED"))),
                "/?msg=added");
        assertEquals(List.of("B", "A"), titles());
        assertEquals(ReadingStatus.READING, service.list().get(0).status());
        assertEquals(ReadingStatus.FINISHED, service.list().get(1).status());
    }

    @Test
    void addWithMissingStatusDefaultsToToRead() {
        // Trace: FR-01, FR-04
        assertRedirect(router.handle(post("/books", form("title", "T", "author", "A"))), "/?msg=added");
        assertEquals(ReadingStatus.TO_READ, service.list().get(0).status());
    }

    @ParameterizedTest
    @CsvSource({"'',Author,title", "Title,'',author", "'   ',Author,title", "Title,'   ',author"})
    void addBlankFieldReturns400WithFieldNamesAndRepopulatesUntrimmed(String title, String author, String field) {
        // Trace: FR-02, FR-10
        WebResponse r = router.handle(post("/books", form("title", title, "author", author)));
        assertError(r, 400, "VALIDATION_FAILED");
        assertTrue(text(r).contains("data-field=\"" + field + "\""));
        assertTrue(text(r).contains("id=\"title\" maxlength=\"200\" value=\"" + title + "\""), text(r));
        assertTrue(text(r).contains("id=\"author\" maxlength=\"200\" value=\"" + author + "\""), text(r));
        assertTrue(service.list().isEmpty());
        assertEquals(0, store.saveCount);
    }

    @Test
    void addRepopulatesEscapedUntrimmedValues() {
        // Trace: FR-02, NFR-03 (escaping)
        WebResponse r = router.handle(post("/books", form("title", "  <b>\"x\"&  ", "author", "", "status", "READING")));
        assertError(r, 400, "VALIDATION_FAILED");
        assertTrue(text(r).contains("value=\"  &lt;b&gt;&quot;x&quot;&amp;  \""), text(r));
        assertFalse(text(r).contains("<b>"));
    }

    @Test
    void addTitleOf200CodePointsAccepted201Rejected() {
        // Trace: FR-03 (length counted in code points)
        String ok = "😀".repeat(200);
        assertRedirect(router.handle(post("/books", form("title", ok, "author", "A"))), "/?msg=added");
        String tooLong = "😀".repeat(201);
        assertError(router.handle(post("/books", form("title", tooLong, "author", "B"))), 400, "VALIDATION_FAILED");
        assertEquals(1, service.list().size());
    }

    @Test
    void addInvalidStatusReturns400AndLeavesDataUnchanged() {
        // Trace: FR-04
        seed("Keep", "Me", ReadingStatus.TO_READ);
        int saves = store.saveCount;
        WebResponse r = router.handle(post("/books", form("title", "N", "author", "M", "status", "DONE")));
        assertError(r, 400, "VALIDATION_FAILED");
        assertTrue(text(r).contains("data-field=\"status\""));
        assertEquals(List.of("Keep"), titles());
        assertEquals(saves, store.saveCount);
    }

    @Test
    void addCaseInsensitiveDuplicateReturns409WithRepopulation() {
        // Trace: FR-05
        seed("Dune", "Herbert", ReadingStatus.TO_READ);
        WebResponse r = router.handle(post("/books", form("title", "DUNE ", "author", "herbert")));
        assertError(r, 409, "DUPLICATE_BOOK");
        assertTrue(text(r).contains("value=\"DUNE \""), text(r));
        assertEquals(1, service.list().size());
    }

    @Test
    void addWithFailingStoreReturns500StorageErrorAndListUnchanged() {
        // Trace: FR-10, FR-01 (not applied when not saved)
        FailingStore failing = new FailingStore();
        BookService svc = serviceOver(failing);
        Router rt = new Router(new RequestGuard(PORT), svc);
        failing.failing = true;
        WebResponse r = rt.handle(post("/books", form("title", "T", "author", "A")));
        assertError(r, 500, "STORAGE_WRITE_FAILED");
        assertTrue(text(r).contains("value=\"T\""));
        assertTrue(svc.list().isEmpty());
    }

    // ---- POST /books/{id}/status [FR-07, F-09] ----

    @ParameterizedTest
    @CsvSource({"TO_READ,READING", "TO_READ,FINISHED", "READING,TO_READ", "READING,FINISHED", "FINISHED,TO_READ",
            "FINISHED,READING", "TO_READ,TO_READ", "READING,READING", "FINISHED,FINISHED"})
    void updateAllNineTransitionsRedirect(ReadingStatus from, ReadingStatus to) {
        // Trace: FR-07 (including same-status success)
        seed("T", "A", from);
        WebResponse r = router.handle(post("/books/1/status", form("status", to.name())));
        assertRedirect(r, "/?msg=updated");
        assertEquals(to, service.list().get(0).status());
    }

    @Test
    void updateInvalidStatusReturns400WithBlankAddForm() {
        // Trace: FR-07, FR-04
        seed("T", "A", ReadingStatus.TO_READ);
        WebResponse r = router.handle(post("/books/1/status", form("status", "DONE")));
        assertError(r, 400, "VALIDATION_FAILED");
        assertBlankAddForm(r);
        assertEquals(ReadingStatus.TO_READ, service.list().get(0).status());
    }

    @Test
    void updateMissingStatusFieldReturns400() {
        // Trace: FR-07
        seed("T", "A", ReadingStatus.TO_READ);
        assertError(router.handle(post("/books/1/status", "")), 400, "VALIDATION_FAILED");
    }

    @Test
    void updateUnknownIdReturns404WithBlankAddForm() {
        // Trace: FR-07
        seed("T", "A", ReadingStatus.TO_READ);
        WebResponse r = router.handle(post("/books/99/status", form("status", "READING")));
        assertError(r, 404, "BOOK_NOT_FOUND");
        assertBlankAddForm(r);
    }

    @Test
    void updateWithFailingStoreReturns500AndKeepsStatus() {
        // Trace: FR-07, FR-10
        FailingStore failing = new FailingStore();
        BookService svc = serviceOver(failing);
        Router rt = new Router(new RequestGuard(PORT), svc);
        assertTrue(svc.addBook("T", "A", "TO_READ").isSuccess());
        failing.failing = true;
        WebResponse r = rt.handle(post("/books/1/status", form("status", "READING")));
        assertError(r, 500, "STORAGE_WRITE_FAILED");
        assertBlankAddForm(r);
        assertEquals(ReadingStatus.TO_READ, svc.list().get(0).status());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-1", "0", "000", "+5", "1.5", "%31", "9223372036854775808",
            "12345678901234567890", "1a", " 1"})
    void updateWithBadIdReturns404WithoutReadingBodyOrMutating(String id) {
        // Trace: F-09, FR-07 (id parsed before the body is read; digits only; overflow safe)
        seed("T", "A", ReadingStatus.TO_READ);
        int saves = store.saveCount;
        WebResponse r = router.handle(postUnreadable("/books/" + id + "/status"));
        assertError(r, 404, "BOOK_NOT_FOUND");
        assertBlankAddForm(r);
        assertEquals(saves, store.saveCount);
        assertEquals(ReadingStatus.TO_READ, service.list().get(0).status());
    }

    @Test
    void updateIdWithLeadingZerosIsAccepted() {
        // Trace: F-09, FR-07 (0005 is id 5)
        for (int i = 1; i <= 5; i++) {
            seed("T" + i, "A", ReadingStatus.TO_READ);
        }
        assertRedirect(router.handle(post("/books/0005/status", form("status", "FINISHED"))), "/?msg=updated");
        assertEquals(ReadingStatus.FINISHED, service.list().get(4).status());
        assertEquals(ReadingStatus.TO_READ, service.list().get(0).status());
    }

    @Test
    void updateBadIdWithMalformedBodyReturns404NotBadRequest() {
        // Trace: F-09 (id first)
        assertError(router.handle(post("/books/abc/status", "status=%ZZ")), 404, "BOOK_NOT_FOUND");
    }

    @Test
    void updateBodyErrorsReturn400And413WithoutRepopulation() {
        // Trace: FR-10, NFR-02
        seed("T", "A", ReadingStatus.TO_READ);
        WebResponse bad = router.handle(post("/books/1/status", "status=%ZZ"));
        assertError(bad, 400, "BAD_REQUEST");
        assertBlankAddForm(bad);
        byte[] big = new byte[16385];
        java.util.Arrays.fill(big, (byte) 'a');
        assertError(router.handle(postBytes("/books/1/status", big, null, -1)), 413, "PAYLOAD_TOO_LARGE");
    }

    // ---- routing and methods ----

    @ParameterizedTest
    @ValueSource(strings = {"/nope", "/books/", "/books/1/status/", "/books/1/status/x", "/books//status",
            "/%62ooks", "/index.html", "/Books", "/BOOKS/1/status", "/books/1/Status", "//", ""})
    void unknownPathsReturn404RouteNotFoundForGetAndPost(String path) {
        // Trace: FR-10 (exact, case-sensitive, raw path)
        assertError(router.handle(get(path, null)), 404, "ROUTE_NOT_FOUND");
        assertError(router.handle(post(path, "")), 404, "ROUTE_NOT_FOUND");
    }

    @Test
    void percentEncodedIdSegmentIsNotDecodedAndIsBookNotFound() {
        // Trace: F-09
        seed("T", "A", ReadingStatus.TO_READ);
        assertError(router.handle(post("/books/%31/status", form("status", "READING"))), 404, "BOOK_NOT_FOUND");
        assertEquals(ReadingStatus.TO_READ, service.list().get(0).status());
    }

    @ParameterizedTest
    @CsvSource({"GET,/books,POST", "PUT,/books/1/status,POST", "DELETE,/,GET", "HEAD,/,GET", "OPTIONS,/,GET",
            "POST,/,GET", "GET,/books/1/status,POST", "HEAD,/books,POST", "PATCH,/books,POST"})
    void wrongMethodOnKnownPathReturns405WithAllow(String method, String path, String allow) {
        // Trace: FR-10 (no implicit HEAD)
        WebRequest req = new WebRequest(method, path, null, headers(HOST, "Content-Type", FORM), -1,
                new ByteArrayInputStream(new byte[0]));
        WebResponse r = router.handle(req);
        assertError(r, 405, "METHOD_NOT_ALLOWED");
        assertEquals(allow, r.headers().get("Allow"));
    }

    @Test
    void headOnUnknownPathReturns404() {
        WebRequest req = new WebRequest("HEAD", "/nope", null, headers(HOST), -1, new ByteArrayInputStream(new byte[0]));
        assertError(router.handle(req), 404, "ROUTE_NOT_FOUND");
    }

    // ---- guard precedence [NFR-02] ----

    @ParameterizedTest
    @ValueSource(strings = {"evil.com", "localhost:9999", "localhost", "127.0.0.1:80", "evil.com:8080"})
    void wrongHostOnPostReturns403WithoutReadingBody(String host) {
        // Trace: NFR-02
        WebRequest req = new WebRequest("POST", "/books", null, headers(host, "Content-Type", FORM), -1,
                new UnreadableBody());
        assertError(router.handle(req), 403, "FORBIDDEN_ORIGIN");
    }

    @Test
    void missingHostReturns403() {
        WebRequest req = new WebRequest("GET", "/", null, headers(null), -1, new UnreadableBody());
        assertError(router.handle(req), 403, "FORBIDDEN_ORIGIN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "http://evil.com", "http://localhost:9999", "https://localhost:8080"})
    void badOriginOnPostReturns403WithoutReadingBody(String origin) {
        // Trace: NFR-02
        WebRequest req = new WebRequest("POST", "/books", null,
                headers(HOST, "Content-Type", FORM, "Origin", origin), -1, new UnreadableBody());
        assertError(router.handle(req), 403, "FORBIDDEN_ORIGIN");
        assertTrue(service.list().isEmpty());
    }

    @Test
    void sameOriginPostPasses() {
        // Trace: NFR-02
        byte[] b = form("title", "T", "author", "A").getBytes(StandardCharsets.UTF_8);
        WebRequest req = new WebRequest("POST", "/books", null,
                headers(HOST, "Content-Type", FORM, "Origin", "http://" + HOST), b.length, new ByteArrayInputStream(b));
        assertRedirect(router.handle(req), "/?msg=added");
    }

    @Test
    void getWithBadHostReturns403EvenOnUnknownPath() {
        // Trace: NFR-02 (guard before 404)
        WebRequest req = new WebRequest("GET", "/nope", null, headers("evil.com"), -1, new UnreadableBody());
        assertError(router.handle(req), 403, "FORBIDDEN_ORIGIN");
    }

    @Test
    void badHostBeatsMethodNotAllowed() {
        // Trace: NFR-02 (guard before 405)
        WebRequest req = new WebRequest("DELETE", "/", null, headers("evil.com"), -1, new UnreadableBody());
        assertError(router.handle(req), 403, "FORBIDDEN_ORIGIN");
    }

    @Test
    void postToUnknownPathWithBadContentTypeReturns415() {
        // Trace: NFR-02 (guard before 404)
        WebRequest req = new WebRequest("POST", "/nope", null, headers(HOST, "Content-Type", "text/plain"), 0,
                new UnreadableBody());
        assertError(router.handle(req), 415, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void postWithDeclaredLength16385Returns413WithoutReadingBody() {
        // Trace: NFR-02, NFR-03
        assertError(router.handle(postBytes("/books", null, new UnreadableBody(), 16385)), 413, "PAYLOAD_TOO_LARGE");
        assertError(router.handle(postBytes("/books/1/status", null, new UnreadableBody(), 16385)), 413,
                "PAYLOAD_TOO_LARGE");
    }

    // ---- body errors ----

    @Test
    void malformedPercentEscapeReturns400WithoutRepopulation() {
        // Trace: NFR-02, FR-10
        WebResponse r = router.handle(post("/books", "title=Hello%ZZ&author=Someone"));
        assertError(r, 400, "BAD_REQUEST");
        assertBlankAddForm(r);
        assertFalse(text(r).contains("Someone"));
    }

    @Test
    void malformedUtf8BodyReturns400WithoutRepopulation() {
        // Trace: NFR-02
        byte[] bad = {'t', 'i', 't', 'l', 'e', '=', (byte) 0xC3, (byte) 0x28};
        WebResponse r = router.handle(postBytes("/books", bad, null, bad.length));
        assertError(r, 400, "BAD_REQUEST");
        assertBlankAddForm(r);
    }

    @Test
    void bodyOver16KiBWithUnknownLengthReturns413() {
        // Trace: NFR-02, NFR-03 (bounded by bytes read, not by header)
        byte[] big = new byte[16385];
        java.util.Arrays.fill(big, (byte) 'a');
        assertError(router.handle(postBytes("/books", big, null, -1)), 413, "PAYLOAD_TOO_LARGE");
        assertTrue(service.list().isEmpty());
    }

    // ---- every response carries the security headers ----

    @Test
    void everyKindOfResponseCarriesSecurityHeaders() {
        // Trace: NFR-02
        seed("T", "A", ReadingStatus.TO_READ);
        List<WebResponse> all = List.of(
                router.handle(get("/", null)),
                router.handle(post("/books", form("title", "N", "author", "M"))),
                router.handle(post("/books/1/status", form("status", "READING"))),
                router.handle(post("/books", "")),
                router.handle(get("/nope", null)),
                router.handle(get("/books", null)),
                router.handle(post("/books", "x=%ZZ")),
                router.handle(new WebRequest("GET", "/", null, headers("evil.com"), -1, null)),
                router.handle(new WebRequest("POST", "/books", null, headers(HOST, "Content-Type", "text/plain"), 0, null)));
        for (WebResponse r : all) {
            assertSecurityHeaders(r);
        }
        assertEquals(List.of(200, 303, 303, 400, 404, 405, 400, 403, 415),
                all.stream().map(WebResponse::status).toList());
    }

    // ---- catch-all ----

    @Test
    void unexpectedExceptionReturnsGeneric500AndLogsOnlyClassName() {
        // Trace: FR-10, NFR-03 (no leakage of exception detail or submitted content)
        ExplodingStore exploding = new ExplodingStore();
        BookService svc = serviceOver(exploding);
        Router rt = new Router(new RequestGuard(PORT), svc);
        exploding.armed = true;
        PrintStream original = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        WebResponse r;
        try {
            System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));
            r = rt.handle(post("/books", form("title", "SubmittedTitle", "author", "SubmittedAuthor")));
        } finally {
            System.setErr(original);
        }
        assertError(r, 500, "INTERNAL_ERROR");
        String body = text(r);
        assertFalse(body.contains("secret-detail"));
        assertFalse(body.contains("RuntimeException"));
        assertFalse(body.contains("at com."));
        assertFalse(body.contains("SubmittedTitle"));
        assertBlankAddForm(r);
        String err = captured.toString(StandardCharsets.UTF_8);
        assertTrue(err.contains("Request handling failed: java.lang.RuntimeException"), err);
        assertFalse(err.contains("SubmittedTitle"));
        assertFalse(err.contains("SubmittedAuthor"));
        assertTrue(svc.list().isEmpty());
    }

    @Test
    void unexpectedExceptionOnUpdateReturnsGeneric500() {
        // Trace: FR-10
        ExplodingStore exploding = new ExplodingStore();
        BookService svc = serviceOver(exploding);
        Router rt = new Router(new RequestGuard(PORT), svc);
        assertTrue(svc.addBook("T", "A", "TO_READ").isSuccess());
        exploding.armed = true;
        PrintStream original = System.err;
        WebResponse r;
        try {
            System.setErr(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
            r = rt.handle(post("/books/1/status", form("status", "READING")));
        } finally {
            System.setErr(original);
        }
        assertError(r, 500, "INTERNAL_ERROR");
        assertFalse(text(r).contains("secret-detail"));
    }
}
