package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Traces: NFR-02, FR-10, F-02. */
class RequestGuardTest {

    private static final int PORT = 43817;
    private static final String FORM = "application/x-www-form-urlencoded";
    private final RequestGuard guard = new RequestGuard(PORT);

    private static Map<String, List<String>> headers(String... kv) {
        Map<String, List<String>> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.computeIfAbsent(kv[i], k -> new ArrayList<>()).add(kv[i + 1]);
        }
        return m;
    }

    private static String host() {
        return "127.0.0.1:" + PORT;
    }

    private static Map<String, List<String>> validPost(String... extra) {
        Map<String, List<String>> m = headers("Host", host(), "Content-Type", FORM);
        for (int i = 0; i < extra.length; i += 2) {
            m.computeIfAbsent(extra[i], k -> new ArrayList<>()).add(extra[i + 1]);
        }
        return m;
    }

    private Optional<AppError> post(Map<String, List<String>> h) {
        return guard.check("POST", h, 10);
    }

    private static void assertCode(ErrorCode code, Optional<AppError> r) {
        assertTrue(r.isPresent(), "expected rejection " + code);
        assertEquals(code, r.get().code());
        assertEquals(HttpErrorMapping.error(code).message(), r.get().message());
    }

    private static void assertPass(Optional<AppError> r) {
        assertTrue(r.isEmpty(), () -> "expected pass but got " + r);
    }

    // ---- Host ----

    @ParameterizedTest
    @ValueSource(strings = {
        "localhost:43817", "127.0.0.1:43817", "[::1]:43817", "LOCALHOST:43817", "  localhost:43817\t", "[::1]:43817"
    })
    void hostAllowedForms(String host) {
        assertPass(guard.check("GET", headers("Host", host), -1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "example.com:43817", "localhost:43818", "localhost", "localhost.:43817", "[0:0:0:0:0:0:0:1]:43817",
        "0.0.0.0:43817", "127.0.0.2:43817", "user@localhost:43817", "localhost:43817/path", "local host:43817",
        "localhost:043817", "localhost:80", "", "   "
    })
    void hostRejected(String host) {
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, guard.check("GET", headers("Host", host), -1));
    }

    @Test
    void missingHostRejected() {
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, guard.check("GET", new HashMap<>(), -1));
    }

    @Test
    void duplicateHostRejectedEvenIfIdentical() {
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                guard.check("GET", headers("Host", "localhost:43817", "Host", "localhost:43817"), -1));
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                guard.check("GET", headers("Host", "localhost:43817", "Host", "127.0.0.1:43817"), -1));
        Map<String, List<String>> oneEntryTwoValues = new HashMap<>();
        oneEntryTwoValues.put("Host", List.of("localhost:43817", "localhost:43817"));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, guard.check("GET", oneEntryTwoValues, -1));
    }

    @Test
    void portIsNotHardcoded() {
        RequestGuard other = new RequestGuard(8080);
        assertPass(other.check("GET", headers("Host", "localhost:8080"), -1));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, other.check("GET", headers("Host", "localhost:43817"), -1));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, guard.check("GET", headers("Host", "localhost:8080"), -1));
    }

    @Test
    void lowercaseHeaderNamesWork() {
        assertPass(guard.check(
                "POST",
                headers("host", host(), "content-type", FORM, "origin", "http://localhost:43817"),
                5));
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                guard.check("POST", headers("host", host(), "content-type", FORM, "origin", "null"), 5));
    }

    // ---- Origin / Sec-Fetch-Site ----

    @Test
    void noOriginNoFetchSitePasses() {
        assertPass(post(validPost()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://localhost:43817", "http://127.0.0.1:43817", "http://[::1]:43817", "HTTP://LocalHost:43817"
    })
    void validOriginPasses(String origin) {
        assertPass(post(validPost("Origin", origin)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "null", "https://localhost:43817", "http://evil.example:43817", "http://localhost:43818",
        "http://localhost", "localhost:43817", "http://localhost:43817/", "http://localhost:43817/x",
        "http://localhost:43817?a=1", "http://localhost:43817#f", "", "http://user@localhost:43817"
    })
    void badOriginRejected(String origin) {
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, post(validPost("Origin", origin)));
    }

    @Test
    void duplicateOriginRejected() {
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                post(validPost("Origin", "http://localhost:43817", "Origin", "http://localhost:43817")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"same-origin", "none", "SAME-ORIGIN", " None "})
    void fetchSiteAllowed(String v) {
        assertPass(post(validPost("Sec-Fetch-Site", v)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"same-site", "cross-site", "", "garbage", "same-origin, cross-site"})
    void fetchSiteRejected(String v) {
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, post(validPost("Sec-Fetch-Site", v)));
    }

    @Test
    void validOriginOverridesHostileFetchSite() {
        assertPass(post(validPost("Origin", "http://localhost:43817", "Sec-Fetch-Site", "cross-site")));
    }

    @Test
    void badOriginNotRescuedBySameOrigin() {
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, post(validPost("Origin", "null", "Sec-Fetch-Site", "same-origin")));
    }

    @Test
    void nonPostIgnoresOriginAndFetchSite() {
        assertPass(guard.check(
                "GET", headers("Host", host(), "Origin", "http://evil.example", "Sec-Fetch-Site", "cross-site"), -1));
    }

    // ---- Content-Type ----

    @ParameterizedTest
    @ValueSource(strings = {
        FORM, FORM + "; charset=UTF-8", "Application/X-WWW-Form-Urlencoded", "  " + FORM + "  ;charset=utf-8",
        FORM + ";"
    })
    void contentTypeAccepted(String ct) {
        assertPass(post(headers("Host", host(), "Content-Type", ct)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "text/plain", "", "application/json", "multipart/form-data; boundary=x", FORM + "x", "x" + FORM,
        "application/x-www-form-urlencoded-extra; charset=UTF-8"
    })
    void contentTypeRejected(String ct) {
        assertCode(ErrorCode.UNSUPPORTED_MEDIA_TYPE, post(headers("Host", host(), "Content-Type", ct)));
    }

    @Test
    void missingContentTypeRejected() {
        assertCode(ErrorCode.UNSUPPORTED_MEDIA_TYPE, post(headers("Host", host())));
    }

    @Test
    void duplicateContentTypeRejected() {
        assertCode(
                ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                post(headers("Host", host(), "Content-Type", FORM, "Content-Type", FORM)));
    }

    // ---- Content-Length ----

    @Test
    void sizeBoundaries() {
        assertEquals(16384, RequestGuard.MAX_BODY_BYTES);
        assertPass(guard.check("POST", validPost(), 16384));
        assertCode(ErrorCode.PAYLOAD_TOO_LARGE, guard.check("POST", validPost(), 16385));
        assertPass(guard.check("POST", validPost(), -1));
        assertPass(guard.check("POST", validPost(), 0));
    }

    // ---- Order ----

    @Test
    void checkOrder() {
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                guard.check("POST", headers("Host", "evil.example", "Origin", "null", "Content-Type", FORM), 1));
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                guard.check("POST", headers("Host", host(), "Origin", "null", "Content-Type", "text/plain"), 1));
        assertCode(
                ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                guard.check("POST", headers("Host", host(), "Content-Type", "text/plain"), 16385));
    }

    // ---- Other methods ----

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS", "PUT", "DELETE", "PATCH"})
    void nonPostOnlyHostChecked(String method) {
        assertPass(guard.check(method, headers("Host", host()), 999999));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, guard.check(method, headers("Host", "evil.example"), -1));
    }

    @Test
    void methodIsCaseSensitive() {
        // "post" is not POST, so only Host is checked.
        assertPass(guard.check("post", headers("Host", host(), "Origin", "null"), 99999));
    }

    // ---- Totality ----

    @Test
    void nullInputsNeverThrow() {
        assertCode(
                ErrorCode.FORBIDDEN_ORIGIN,
                assertDoesNotThrow(() -> guard.check(null, headers("Host", host()), -1)));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, assertDoesNotThrow(() -> guard.check("GET", null, -1)));
        Map<String, List<String>> nullValue = new HashMap<>();
        nullValue.put("Host", null);
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, assertDoesNotThrow(() -> guard.check("GET", nullValue, -1)));
        Map<String, List<String>> nullKey = new HashMap<>();
        nullKey.put(null, List.of("x"));
        nullKey.put("Host", List.of(host()));
        assertPass(assertDoesNotThrow(() -> guard.check("GET", nullKey, -1)));
        Map<String, List<String>> nullElement = new HashMap<>();
        nullElement.put("Host", java.util.Arrays.asList((String) null));
        assertCode(ErrorCode.FORBIDDEN_ORIGIN, assertDoesNotThrow(() -> guard.check("GET", nullElement, -1)));
    }
}
