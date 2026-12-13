package com.readingshelf.domain;

/** Error codes of the standard envelope. HTTP status mapping is owned by the web layer, not here. */
public enum ErrorCode {
    VALIDATION_FAILED,
    DUPLICATE_BOOK,
    BOOK_NOT_FOUND,
    ROUTE_NOT_FOUND,
    METHOD_NOT_ALLOWED,
    FORBIDDEN_ORIGIN,
    BAD_REQUEST,
    PAYLOAD_TOO_LARGE,
    UNSUPPORTED_MEDIA_TYPE,
    STORAGE_WRITE_FAILED,
    INTERNAL_ERROR
}
