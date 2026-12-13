package com.readingshelf.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.integration.TestApp.RawResp;
import com.readingshelf.integration.TestApp.Resp;
import com.readingshelf.web.HttpErrorMapping;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * End-to-end security tests over real sockets: response headers, Host/Origin/Sec-Fetch-Site guard,
 * content type, size and encoding limits, and control-character rejection. Rejected requests must
 * change nothing (dashboard rows and data-file bytes). One app per nested group (close costs ~2 s).
 */
class SecurityIntegrationTest {

    static final String FORM = "Content-Type: application/x-www-form-urlencoded";

    /** One app per nested group, on a private temp directory. */
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    abstract static class AppGroup {
        Path dir;
        TestApp app;

        @BeforeAll
        void startApp() throws Exception {
            dir = Files.createTempDirectory("shelf-sec");
            app = TestApp.start(dir.resolve("books.dat"));
        }

        @AfterAll
        void stopApp() throws IOException {
            try {
                if (app != null) {
                    app.close();
                }
            } finally {
                deleteTree(dir);
            }
        }

        /** Dashboard rows plus data-file bytes, for "nothing changed" comparisons. */
        String snapshot() throws Exception {
            Path file = app.dataFile();
            String bytes = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "<none>";
            return app.get("/").rows() + "|" + bytes;
        }

        String hostLine() {
            return "Host: 127.0.0.1:" + app.port();
        }

        /** Raw POST with the correct Host and form content type plus extra header lines. */
        RawResp post(String path, byte[] body, String... extraHeaders) throws IOException {
            List<String> lines = new ArrayList<>();
            lines.add(hostLine());
            lines.add(FORM);
            lines.addAll(List.of(extraHeaders));
            return app.rawExchange(raw("POST", path, lines, body));
        }
    }

    // ---- helpers shared with FailurePathsIntegrationTest ----

    static void deleteTree(Path dir) throws IOException {
        if (dir == null) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    /** Builds a request; adds Connection: close and Content-Length (unless chunked) when a body is given. */
    static byte[] raw(String method, String path, List<String> headerLines, byte[] body) {
        StringBuilder head = new StringBuilder(method + " " + path + " HTTP/1.1\r\n");
        boolean chunked = false;
        for (String h : headerLines) {
            head.append(h).append("\r\n");
            if (h.toLowerCase().startsWith("transfer-encoding")) {
                chunked = true;
            }
        }
        head.append("Connection: close\r\n");
        if (body != null && !chunked) {
            head.append("Content-Length: ").append(body.length).append("\r\n");
        }
        head.append("\r\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(head.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (body != null) {
            out.writeBytes(body);
        }
        return out.toByteArray();
    }

    static byte[] formBody(String title, String author) {
        return ("title=" + enc(title) + "&author=" + enc(author)).getBytes(StandardCharsets.UTF_8);
    }

    static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    static void assertSecurityHeaders(String csp, String nosniff, String cache) {
        assertEquals(HttpErrorMapping.CONTENT_SECURITY_POLICY, csp);
        assertEquals("nosniff", nosniff);
        assertEquals("no-store", cache);
    }

    static void assertSecurityHeaders(Resp r) {
        assertSecurityHeaders(
                r.header("Content-Security-Policy"), r.header("X-Content-Type-Options"), r.header("Cache-Control"));
    }

    static void assertSecurityHeaders(RawResp r) {
        assertSecurityHeaders(
                r.header("Content-Security-Policy"), r.header("X-Content-Type-Options"), r.header("Cache-Control"));
    }

    /** No stack trace, class name or file path in an error body. */
    static void assertNoLeak(String body, Path dir) {
        assertFalse(body.contains("Exception"), "exception name leaked");
        assertFalse(body.contains("\tat "), "stack trace leaked");
        assertFalse(body.contains("com.readingshelf"), "package name leaked");
        assertFalse(body.contains("books.dat"), "data file name leaked");
        assertFalse(body.contains(dir.toString()), "directory path leaked");
    }

    // ---- groups ----

    @Nested
    class SecurityHeaders extends AppGroup {

        @Test
        void successResponses_carryHeaders() throws Exception {
            assertSecurityHeaders(app.get("/"));
            assertSecurityHeaders(app.addBook("Headers success", "Author", null));
        }

        @Test
        void errorResponses_carryHeaders() throws Exception {
            assertSecurityHeaders(app.get("/missing"));
            assertSecurityHeaders(app.get("/books"));
            assertSecurityHeaders(app.addBook("", "", null));
            assertSecurityHeaders(app.updateStatus(424242, "READING"));
        }

        @Test
        void guardRejections_carryHeaders() throws Exception {
            RawResp badHost = app.rawExchange(raw("GET", "/", List.of("Host: evil.example"), null));
            assertEquals(403, badHost.status());
            assertSecurityHeaders(badHost);
            RawResp wrongType = post("/books", formBody("x", "y"), "Content-Type: text/plain");
            assertEquals(415, wrongType.status());
            assertSecurityHeaders(wrongType);
        }

        @Test
        void errorBodies_haveNoTraceOrPath() throws Exception {
            assertNoLeak(app.get("/missing").body(), dir);
            assertNoLeak(app.addBook("", "", null).body(), dir);
            assertNoLeak(app.rawExchange(raw("GET", "/", List.of("Host: evil.example"), null)).body(), dir);
        }
    }

    @Nested
    class HostHeader extends AppGroup {

        @ParameterizedTest
        @ValueSource(strings = {"evil.example", "evil.example:{port}", "localhost", "127.0.0.1", "127.0.0.1:1",
                "localhost:1", "10.0.0.1:{port}", "127.0.0.1:{port}.evil.example", "127.0.0.1:{port} x"})
        void wrongHost_isForbidden_forGetAndPost(String template) throws Exception {
            String host = template.replace("{port}", Integer.toString(app.port()));
            String before = snapshot();

            RawResp get = app.rawExchange(raw("GET", "/", List.of("Host: " + host), null));
            assertEquals(403, get.status(), host);
            assertTrue(get.body().contains("data-error-code=\"FORBIDDEN_ORIGIN\""));

            RawResp post = app.rawExchange(
                    raw("POST", "/books", List.of("Host: " + host, FORM), formBody("Wrong host " + host, "A")));
            assertEquals(403, post.status(), host);
            assertEquals(before, snapshot());
        }

        @ParameterizedTest
        @ValueSource(strings = {"127.0.0.1:{port}", "localhost:{port}", "LOCALHOST:{port}", "[::1]:{port}"})
        void ownAuthorities_areAccepted(String template) throws Exception {
            String host = template.replace("{port}", Integer.toString(app.port()));
            RawResp get = app.rawExchange(raw("GET", "/", List.of("Host: " + host), null));
            assertEquals(200, get.status(), host);
        }

        @Test
        void duplicateHostHeaders_areForbidden() throws Exception {
            RawResp r = app.rawExchange(raw("GET", "/", List.of(hostLine(), hostLine()), null));
            assertEquals(403, r.status());
        }
    }

    @Nested
    class OriginAndFetchSite extends AppGroup {

        @ParameterizedTest
        @ValueSource(strings = {"Origin: null", "Origin: http://evil.example", "Origin: http://evil.example:{port}",
                "Origin: https://127.0.0.1:{port}", "Origin: http://127.0.0.1", "Origin: http://127.0.0.1:{port}.evil.example",
                "Origin: ", "Sec-Fetch-Site: cross-site", "Sec-Fetch-Site: same-site", "Sec-Fetch-Site: bogus",
                "Sec-Fetch-Site: "})
        void hostileOriginOrFetchSite_isForbiddenAndNothingPersisted(String template) throws Exception {
            String header = template.replace("{port}", Integer.toString(app.port()));
            String before = snapshot();
            RawResp r = post("/books", formBody("Hostile " + template, "Mallory"), header);
            assertEquals(403, r.status(), header);
            assertTrue(r.body().contains("data-error-code=\"FORBIDDEN_ORIGIN\""));
            assertEquals(before, snapshot());
        }

        @ParameterizedTest
        @ValueSource(strings = {"Origin: http://127.0.0.1:{port}", "Origin: http://localhost:{port}",
                "Sec-Fetch-Site: same-origin", "Sec-Fetch-Site: none"})
        void ownOriginOrFetchSite_isAccepted(String template) throws Exception {
            String header = template.replace("{port}", Integer.toString(app.port()));
            String title = "Own origin " + template;
            RawResp r = post("/books", formBody(title, "Alice"), header);
            assertEquals(303, r.status(), header);
            assertNotNull(app.get("/").rowByTitle(title));
        }

        @Test
        void hostileOriginOnStatusUpdate_isForbiddenAndStatusUnchanged() throws Exception {
            assertEquals(303, app.addBook("Fetch site target", "Bob", "TO_READ").status());
            long id = app.get("/").rowByTitle("Fetch site target").id();
            String before = snapshot();
            RawResp r = app.rawExchange(raw("POST", "/books/" + id + "/status",
                    List.of(hostLine(), FORM, "Origin: http://evil.example"), "status=FINISHED".getBytes(StandardCharsets.UTF_8)));
            assertEquals(403, r.status());
            assertEquals(before, snapshot());
        }
    }

    @Nested
    class ContentTypeSizeAndEncoding extends AppGroup {

        private byte[] bodyOfLength(int total) {
            String prefix = "title=Sized&author=Sam&pad=";
            return (prefix + "x".repeat(total - prefix.length())).getBytes(StandardCharsets.UTF_8);
        }

        @ParameterizedTest
        @ValueSource(strings = {"Content-Type: text/plain", "Content-Type: application/json",
                "Content-Type: multipart/form-data; boundary=x", "Content-Type: application/x-www-form-urlencoded2"})
        void wrongContentType_is415AndNothingPersisted(String header) throws Exception {
            String before = snapshot();
            List<String> lines = List.of(hostLine(), header);
            RawResp r = app.rawExchange(raw("POST", "/books", lines, formBody("Typed " + header, "A")));
            assertEquals(415, r.status(), header);
            assertEquals(before, snapshot());
        }

        @Test
        void missingContentType_is415() throws Exception {
            String before = snapshot();
            RawResp r = app.rawExchange(raw("POST", "/books", List.of(hostLine()), formBody("No type", "A")));
            assertEquals(415, r.status());
            assertEquals(before, snapshot());
        }

        @ParameterizedTest
        @ValueSource(strings = {"application/x-www-form-urlencoded; charset=UTF-8",
                "Application/X-WWW-Form-Urlencoded", "application/x-www-form-urlencoded ; charset=utf-8"})
        void contentTypeParametersAndCase_areAccepted(String type) throws Exception {
            String title = "Typed ok " + type.length();
            RawResp r = app.rawExchange(raw("POST", "/books",
                    List.of(hostLine(), "Content-Type: " + type), formBody(title, "A")));
            assertEquals(303, r.status(), type);
        }

        @Test
        void declaredBodyOverLimit_is413AndNothingPersisted() throws Exception {
            String before = snapshot();
            RawResp r = post("/books", bodyOfLength(16 * 1024 + 1));
            assertEquals(413, r.status());
            assertSecurityHeaders(r);
            assertEquals(before, snapshot());
        }

        @Test
        void bodyExactlyAtLimit_isAccepted() throws Exception {
            RawResp r = post("/books", bodyOfLength(16 * 1024));
            assertEquals(303, r.status());
            assertNotNull(app.get("/").rowByTitle("Sized"));
        }

        @Test
        void chunkedBodyOverLimit_is413AndNothingPersisted() throws Exception {
            String before = snapshot();
            byte[] data = bodyOfLength(20000);
            ByteArrayOutputStream chunked = new ByteArrayOutputStream();
            chunked.writeBytes((Integer.toHexString(data.length) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            chunked.writeBytes(data);
            chunked.writeBytes("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            RawResp r = post("/books", chunked.toByteArray(), "Transfer-Encoding: chunked");
            assertEquals(413, r.status());
            assertEquals(before, snapshot());
        }

        @Test
        void invalidUtf8RawBytes_is400AndNothingPersisted() throws Exception {
            String before = snapshot();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.writeBytes("title=Bad".getBytes(StandardCharsets.US_ASCII));
            body.write(0xFF);
            body.writeBytes("&author=A".getBytes(StandardCharsets.US_ASCII));
            RawResp r = post("/books", body.toByteArray());
            assertEquals(400, r.status());
            assertTrue(r.body().contains("data-error-code=\"BAD_REQUEST\""));
            assertEquals(before, snapshot());
        }

        @ParameterizedTest
        @ValueSource(strings = {"title=Bad%FFbyte&author=A", "title=Bad%C3&author=A", "title=Bad%zz&author=A",
                "title=Bad%4&author=A", "title=Bad%&author=A", "title=A&author=%ED%A0%80", "ti%tle=A&author=B"})
        void malformedPercentEscapes_are400AndNothingPersisted(String body) throws Exception {
            String before = snapshot();
            RawResp r = post("/books", body.getBytes(StandardCharsets.UTF_8));
            assertEquals(400, r.status(), body);
            assertTrue(r.body().contains("data-error-code=\"BAD_REQUEST\""));
            assertEquals(before, snapshot());
        }
    }

    @Nested
    class ControlCharacters extends AppGroup {

        @ParameterizedTest
        @ValueSource(strings = {"%00", "%09", "%0A", "%0D", "%1F", "%7F", "%C2%85"})
        void controlCharInTitle_isRejectedAndNothingPersisted(String escape) throws Exception {
            String before = snapshot();
            RawResp r = post("/books", ("title=a" + escape + "b&author=Ann").getBytes(StandardCharsets.UTF_8));
            assertEquals(400, r.status(), escape);
            assertTrue(r.body().contains("Title contains characters that are not allowed."), escape);
            assertEquals(before, snapshot());
        }

        @ParameterizedTest
        @ValueSource(strings = {"%00", "%0A", "%7F"})
        void controlCharInAuthor_isRejectedAndNothingPersisted(String escape) throws Exception {
            String before = snapshot();
            RawResp r = post("/books", ("title=Fine&author=a" + escape + "b").getBytes(StandardCharsets.UTF_8));
            assertEquals(400, r.status(), escape);
            assertTrue(r.body().contains("Author contains characters that are not allowed."), escape);
            assertEquals(before, snapshot());
        }
    }

    /** XSS smoke only; escaping is covered in depth by CoreFlowsIntegrationTest. */
    @Nested
    class StoredScriptAfterRestart {

        @Test
        void storedScriptTitle_isEscapedAfterRestart() throws Exception {
            Path dir = Files.createTempDirectory("shelf-xss");
            try {
                Path file = dir.resolve("books.dat");
                String title = "<script>alert(1)</script>";
                try (TestApp first = TestApp.start(file)) {
                    assertEquals(303, first.addBook(title, "Eve", null).status());
                }
                try (TestApp second = TestApp.start(file)) {
                    Resp page = second.get("/");
                    assertFalse(page.body().contains("<script"));
                    assertNotNull(page.rowByTitle("&lt;script&gt;alert(1)&lt;/script&gt;"));
                }
            } finally {
                deleteTree(dir);
            }
        }
    }
}
