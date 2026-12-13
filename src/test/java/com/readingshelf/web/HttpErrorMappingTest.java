package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.service.BookService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Traces: F-08, FR-10, NFR-02. */
class HttpErrorMappingTest {

    private static final Map<ErrorCode, Integer> STATUS = Map.ofEntries(
            Map.entry(ErrorCode.VALIDATION_FAILED, 400),
            Map.entry(ErrorCode.DUPLICATE_BOOK, 409),
            Map.entry(ErrorCode.BOOK_NOT_FOUND, 404),
            Map.entry(ErrorCode.ROUTE_NOT_FOUND, 404),
            Map.entry(ErrorCode.METHOD_NOT_ALLOWED, 405),
            Map.entry(ErrorCode.FORBIDDEN_ORIGIN, 403),
            Map.entry(ErrorCode.BAD_REQUEST, 400),
            Map.entry(ErrorCode.PAYLOAD_TOO_LARGE, 413),
            Map.entry(ErrorCode.UNSUPPORTED_MEDIA_TYPE, 415),
            Map.entry(ErrorCode.STORAGE_WRITE_FAILED, 500),
            Map.entry(ErrorCode.INTERNAL_ERROR, 500));

    private static final Map<ErrorCode, String> MESSAGE = Map.ofEntries(
            Map.entry(ErrorCode.VALIDATION_FAILED, "Please correct the highlighted fields."),
            Map.entry(ErrorCode.DUPLICATE_BOOK, BookService.DUPLICATE_MESSAGE),
            Map.entry(ErrorCode.BOOK_NOT_FOUND, "That book was not found."),
            Map.entry(ErrorCode.ROUTE_NOT_FOUND, "Page not found."),
            Map.entry(ErrorCode.METHOD_NOT_ALLOWED, "That action is not allowed here."),
            Map.entry(
                    ErrorCode.FORBIDDEN_ORIGIN,
                    "Request rejected: this app only accepts requests from its own page on localhost."),
            Map.entry(ErrorCode.BAD_REQUEST, "The submitted form could not be read."),
            Map.entry(ErrorCode.PAYLOAD_TOO_LARGE, "The submitted data is too large."),
            Map.entry(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "Unsupported form encoding."),
            Map.entry(ErrorCode.STORAGE_WRITE_FAILED, BookService.STORAGE_MESSAGE),
            Map.entry(ErrorCode.INTERNAL_ERROR, "Something went wrong. Please try again."));

    @Test
    void tableCoversAllElevenCodes() {
        assertEquals(11, ErrorCode.values().length);
        assertEquals(11, STATUS.size());
        assertEquals(11, MESSAGE.size());
    }

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void statusMatchesArchitectureTable(ErrorCode code) {
        assertEquals(STATUS.get(code), HttpErrorMapping.status(code));
    }

    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void errorCarriesCodeAndFixedMessage(ErrorCode code) {
        AppError e = HttpErrorMapping.error(code);
        assertEquals(code, e.code());
        assertEquals(MESSAGE.get(code), e.message());
        assertEquals(List.of(), e.fieldErrors());
    }

    @Test
    void serviceOwnedMessagesReuseServiceConstants() {
        assertEquals(BookService.VALIDATION_MESSAGE, HttpErrorMapping.error(ErrorCode.VALIDATION_FAILED).message());
        assertEquals(BookService.DUPLICATE_MESSAGE, HttpErrorMapping.error(ErrorCode.DUPLICATE_BOOK).message());
        assertEquals(BookService.NOT_FOUND_MESSAGE, HttpErrorMapping.error(ErrorCode.BOOK_NOT_FOUND).message());
        assertEquals(BookService.STORAGE_MESSAGE, HttpErrorMapping.error(ErrorCode.STORAGE_WRITE_FAILED).message());
    }

    @Test
    void contentSecurityPolicyIsExact() {
        assertEquals(
                "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'",
                HttpErrorMapping.CONTENT_SECURITY_POLICY);
    }

    @Test
    void securityHeadersAreExactlyThreeInOrder() {
        Map<String, String> h = HttpErrorMapping.securityHeaders();
        assertEquals(3, h.size());
        assertEquals(
                List.of("Content-Security-Policy", "X-Content-Type-Options", "Cache-Control"),
                List.copyOf(h.keySet()));
        assertEquals(HttpErrorMapping.CONTENT_SECURITY_POLICY, h.get("Content-Security-Policy"));
        assertEquals("nosniff", h.get("X-Content-Type-Options"));
        assertEquals("no-store", h.get("Cache-Control"));
    }

    @Test
    void securityHeadersAreUnmodifiable() {
        Map<String, String> h = HttpErrorMapping.securityHeaders();
        assertThrows(UnsupportedOperationException.class, () -> h.put("X-Extra", "1"));
        assertThrows(UnsupportedOperationException.class, () -> h.remove("Cache-Control"));
    }

    @Test
    void allowHeaderNameConstant() {
        assertEquals("Allow", HttpErrorMapping.ALLOW);
    }
}
