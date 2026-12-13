package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.service.BookService;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Single owner of ErrorCode to HTTP status, fixed error messages, and the security headers. */
public final class HttpErrorMapping {

    public static final String CONTENT_SECURITY_POLICY =
            "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";

    public static final String ALLOW = "Allow";

    private HttpErrorMapping() {}

    static int status(ErrorCode code) {
        return switch (code) {
            case VALIDATION_FAILED -> 400;
            case DUPLICATE_BOOK -> 409;
            case BOOK_NOT_FOUND -> 404;
            case ROUTE_NOT_FOUND -> 404;
            case METHOD_NOT_ALLOWED -> 405;
            case FORBIDDEN_ORIGIN -> 403;
            case BAD_REQUEST -> 400;
            case PAYLOAD_TOO_LARGE -> 413;
            case UNSUPPORTED_MEDIA_TYPE -> 415;
            case STORAGE_WRITE_FAILED -> 500;
            case INTERNAL_ERROR -> 500;
        };
    }

    static AppError error(ErrorCode code) {
        String message = switch (code) {
            case VALIDATION_FAILED -> BookService.VALIDATION_MESSAGE;
            case DUPLICATE_BOOK -> BookService.DUPLICATE_MESSAGE;
            case BOOK_NOT_FOUND -> BookService.NOT_FOUND_MESSAGE;
            case ROUTE_NOT_FOUND -> "Page not found.";
            case METHOD_NOT_ALLOWED -> "That action is not allowed here.";
            case FORBIDDEN_ORIGIN ->
                    "Request rejected: this app only accepts requests from its own page on localhost.";
            case BAD_REQUEST -> "The submitted form could not be read.";
            case PAYLOAD_TOO_LARGE -> "The submitted data is too large.";
            case UNSUPPORTED_MEDIA_TYPE -> "Unsupported form encoding.";
            case STORAGE_WRITE_FAILED -> BookService.STORAGE_MESSAGE;
            case INTERNAL_ERROR -> "Something went wrong. Please try again.";
        };
        return AppError.of(code, message);
    }

    static Map<String, String> securityHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        headers.put("X-Content-Type-Options", "nosniff");
        headers.put("Cache-Control", "no-store");
        return Collections.unmodifiableMap(headers);
    }
}
