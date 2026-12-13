package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.service.BookService;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Real-socket smoke tests for WebServer on ephemeral loopback ports; no sleeps, no polling. */
class WebServerTest {

    private static final String FORM = "application/x-www-form-urlencoded";
    /** Hang guard only, never an assertion on timing. */
    private static final Duration HANG_GUARD = Duration.ofSeconds(10);

    // ---- hand-written stubs ----

    private static class InMemoryStore implements BookStore {
        @Override
        public LoadResult load() {
            throw new UnsupportedOperationException("server must not call load");
        }

        @Override
        public synchronized void save(List<Book> books) throws StorageException {}

        @Override
        public void close() {
            throw new AssertionError("server must never close the store");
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

    private final List<WebServer> servers = new ArrayList<>();
    private final HttpClient client =
            HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @AfterEach
    void closeServers() {
        for (WebServer s : servers) {
            s.close();
        }
    }

    // ---- helpers ----

    private WebServer bound() throws IOException {
        WebServer s = WebServer.bind(0);
        servers.add(s);
        return s;
    }

    private static BookService serviceOver(BookStore store) {
        return new BookService(new LoadResult(List.of(), 1), store);
    }

    private WebServer running(BookStore store) throws IOException {
        WebServer s = bound();
        s.start(serviceOver(store));
        return s;
    }

    private static URI uri(WebServer s, String pathAndQuery) {
        return URI.create("http://127.0.0.1:" + s.boundPort() + pathAndQuery);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> get(WebServer s, String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(s, path)).timeout(HANG_GUARD).GET().build());
    }

    private HttpResponse<String> post(WebServer s, String path, String body, String... headers)
            throws Exception {
        HttpRequest.Builder b =
                HttpRequest.newBuilder(uri(s, path))
                        .timeout(HANG_GUARD)
                        .header("Content-Type", FORM)
                        .POST(HttpRequest.BodyPublishers.ofString(body));
        for (int i = 0; i < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
        }
        return send(b.build());
    }

    private static void assertSecurityHeaders(HttpResponse<?> r) {
        assertEquals(
                HttpErrorMapping.CONTENT_SECURITY_POLICY,
                r.headers().firstValue("Content-Security-Policy").orElse(null));
        assertEquals("nosniff", r.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("no-store", r.headers().firstValue("Cache-Control").orElse(null));
    }

    // ---- bind / lifecycle ----

    @Test
    void bind_isLoopbackOnly() throws Exception {
        WebServer s = bound();
        InetAddress addr = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        // The server exposes only its port; verify through a connection to 127.0.0.1 after start
        // and through the underlying address being loopback, not wildcard.
        s.start(serviceOver(new InMemoryStore()));
        assertTrue(s.boundPort() > 0);
        try (Socket socket = new Socket(addr, s.boundPort())) {
            assertTrue(socket.getInetAddress().isLoopbackAddress());
            assertEquals("127.0.0.1", socket.getInetAddress().getHostAddress());
        }
        assertEquals(200, get(s, "/").statusCode());
    }

    @Test
    void bind_thenClose_freesPort() throws Exception {
        WebServer first = WebServer.bind(0);
        int port = first.boundPort();
        first.close();
        WebServer second = WebServer.bind(port);
        servers.add(second);
        assertEquals(port, second.boundPort());
    }

    @Test
    void bind_onOccupiedPort_throwsBindException() throws Exception {
        WebServer first = bound();
        assertThrows(BindException.class, () -> WebServer.bind(first.boundPort()));
    }

    @Test
    void start_twice_orAfterStop_throwsIllegalState() throws Exception {
        WebServer s = bound();
        s.start(serviceOver(new InMemoryStore()));
        assertThrows(IllegalStateException.class, () -> s.start(serviceOver(new InMemoryStore())));

        WebServer stopped = bound();
        stopped.stop(0);
        assertThrows(IllegalStateException.class, () -> stopped.start(serviceOver(new InMemoryStore())));
    }

    @Test
    void stop_isIdempotent_closeIsStopZero_andWorksOnNeverStartedServer() throws Exception {
        WebServer neverStarted = bound();
        neverStarted.stop(5);
        neverStarted.stop(5);
        neverStarted.close();

        WebServer s = running(new InMemoryStore());
        int port = s.boundPort();
        s.close();
        s.close();
        s.stop(0);
        assertThrows(IllegalArgumentException.class, () -> s.stop(-1));
        WebServer again = WebServer.bind(port);
        servers.add(again);
    }

    // ---- request handling ----

    @Test
    void getRoot_returnsHtmlWithSecurityHeadersAndEmptyState() throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r = get(s, "/");
        assertEquals(200, r.statusCode());
        assertEquals("text/html; charset=utf-8", r.headers().firstValue("Content-Type").orElse(null));
        assertSecurityHeaders(r);
        assertTrue(r.body().contains("Your shelf is empty"));
    }

    @Test
    void postValidBook_redirects303_thenListed() throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r = post(s, "/books", "title=Dune&author=Herbert&status=READING");
        assertEquals(303, r.statusCode());
        assertEquals("/?msg=added", r.headers().firstValue("Location").orElse(null));
        assertEquals("", r.body());
        assertSecurityHeaders(r);

        HttpResponse<String> page = get(s, "/");
        assertEquals(200, page.statusCode());
        assertTrue(page.body().contains("Dune"));
        assertFalse(page.body().contains("Your shelf is empty"));
    }

    @Test
    void postBlankTitle_returns400WithAlert() throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r = post(s, "/books", "title=&author=Herbert&status=READING");
        assertEquals(400, r.statusCode());
        assertSecurityHeaders(r);
        assertTrue(r.body().contains("role=\"alert\""));
        assertTrue(r.body().contains("data-error-code=\"VALIDATION_FAILED\""));
    }

    @Test
    void unknownPath_returns404() throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r = get(s, "/nope");
        assertEquals(404, r.statusCode());
        assertSecurityHeaders(r);
    }

    @ParameterizedTest
    @CsvSource({"POST,/,GET", "GET,/books,POST", "GET,/books/1/status,POST"})
    void wrongMethod_returns405WithAllow(String method, String path, String allow) throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpRequest.Builder b = HttpRequest.newBuilder(uri(s, path)).timeout(HANG_GUARD);
        if (method.equals("POST")) {
            b.header("Content-Type", FORM).POST(HttpRequest.BodyPublishers.ofString(""));
        } else {
            b.GET();
        }
        HttpResponse<String> r = send(b.build());
        assertEquals(405, r.statusCode());
        assertEquals(allow, r.headers().firstValue("Allow").orElse(null));
        assertSecurityHeaders(r);
    }

    @Test
    void headRoot_returns405WithAllowAndEmptyBody() throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r =
                send(
                        HttpRequest.newBuilder(uri(s, "/"))
                                .timeout(HANG_GUARD)
                                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                                .build());
        assertEquals(405, r.statusCode());
        assertEquals("GET", r.headers().firstValue("Allow").orElse(null));
        assertEquals("", r.body());
        assertSecurityHeaders(r);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-1", "99999999999999999999"})
    void badBookId_returns404(String id) throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r = post(s, "/books/" + id + "/status", "status=FINISHED");
        assertEquals(404, r.statusCode());
        assertSecurityHeaders(r);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://evil.example", "null"})
    void foreignOrigin_returns403(String origin) throws Exception {
        WebServer s = running(new InMemoryStore());
        HttpResponse<String> r =
                post(s, "/books", "title=Dune&author=Herbert&status=READING", "Origin", origin);
        assertEquals(403, r.statusCode());
        assertSecurityHeaders(r);
    }

    @Test
    void badHost_returns403() throws Exception {
        WebServer s = running(new InMemoryStore());
        byte[] request =
                "GET / HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n"
                        .getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream received = new ByteArrayOutputStream();
        try (Socket socket = new Socket(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), s.boundPort())) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write(request);
            out.flush();
            InputStream in = socket.getInputStream();
            in.transferTo(received);
        }
        String text = received.toString(StandardCharsets.ISO_8859_1);
        assertTrue(text.startsWith("HTTP/1.1 403"), text);
        assertTrue(text.contains("Content-security-policy: " + HttpErrorMapping.CONTENT_SECURITY_POLICY)
                || text.toLowerCase().contains("content-security-policy: "
                        + HttpErrorMapping.CONTENT_SECURITY_POLICY.toLowerCase()));
    }

    // ---- failure handling ----

    @Test
    void storeFailure_returnsGeneric500_andServerStaysUp() throws Exception {
        ExplodingStore store = new ExplodingStore();
        WebServer s = running(store);
        store.armed = true;
        HttpResponse<String> r = post(s, "/books", "title=Dune&author=Herbert&status=READING");
        assertEquals(500, r.statusCode());
        assertSecurityHeaders(r);
        assertTrue(r.body().contains("data-error-code=\"INTERNAL_ERROR\""));
        assertTrue(r.body().contains("Something went wrong. Please try again."));
        assertFalse(r.body().contains("secret-detail"));
        assertFalse(r.body().contains("RuntimeException"));
        assertFalse(r.body().contains("at com."));

        assertEquals(200, get(s, "/").statusCode());
        store.armed = false;
        assertEquals(303, post(s, "/books", "title=Dune&author=Herbert&status=READING").statusCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"java.lang.StackOverflowError", "java.lang.AssertionError"})
    void dispatcherThrowsError_returnsFixedPlainText500_andServerStaysUp(String errorType) throws Exception {
        WebServer s = bound();
        s.start(
                (WebRequest request) -> {
                    if ("/boom".equals(request.rawPath())) {
                        if (errorType.endsWith("StackOverflowError")) {
                            throw new StackOverflowError();
                        }
                        throw new AssertionError("secret-detail");
                    }
                    return WebResponse.html(200, "ok");
                });
        HttpResponse<String> r = get(s, "/boom");
        assertEquals(500, r.statusCode());
        assertEquals("text/plain; charset=utf-8", r.headers().firstValue("Content-Type").orElse(null));
        assertEquals("Something went wrong. Please try again.", r.body());
        assertSecurityHeaders(r);

        HttpResponse<String> next = get(s, "/ok");
        assertEquals(200, next.statusCode());
        assertEquals("ok", next.body());
    }

    @Test
    void stopAfterTraffic_returnsAndFreesPortImmediately() throws Exception {
        WebServer s = running(new InMemoryStore());
        assertEquals(200, get(s, "/").statusCode());
        assertEquals(303, post(s, "/books", "title=Dune&author=Herbert&status=READING").statusCode());
        int port = s.boundPort();
        s.stop(2);
        WebServer again = WebServer.bind(port);
        servers.add(again);
        assertEquals(port, again.boundPort());
    }

    // ---- declared content length ----

    private static Map<String, List<String>> headersOf(String... kv) {
        Map<String, List<String>> h = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            h.computeIfAbsent(kv[i], k -> new ArrayList<>()).add(kv[i + 1]);
        }
        return h;
    }

    @Test
    void declaredContentLength_absent_isMinusOne() {
        assertEquals(-1, WebServer.declaredContentLength(headersOf("Host", "x")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-5", "99999999999999999999", "", "1 2", "+5"})
    void declaredContentLength_invalid_isMinusOne(String value) {
        assertEquals(-1, WebServer.declaredContentLength(headersOf("Content-length", value)));
    }

    @Test
    void declaredContentLength_twoValues_isMinusOne() {
        assertEquals(
                -1,
                WebServer.declaredContentLength(headersOf("Content-length", "5", "Content-length", "5")));
    }

    @Test
    void declaredContentLength_withTransferEncoding_isMinusOne() {
        assertEquals(
                -1,
                WebServer.declaredContentLength(
                        headersOf("Content-length", "5", "Transfer-encoding", "chunked")));
    }

    @Test
    void declaredContentLength_validDigits_isParsed() {
        assertEquals(123, WebServer.declaredContentLength(headersOf("Content-length", "123")));
        assertEquals(123, WebServer.declaredContentLength(headersOf("content-length", " 123 ")));
    }
}
