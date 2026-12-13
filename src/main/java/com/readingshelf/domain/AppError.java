package com.readingshelf.domain;

import java.util.List;
import java.util.Objects;

/** Standard error envelope: code, user-safe message, and optional per-field errors. */
public record AppError(ErrorCode code, String message, List<FieldError> fieldErrors) {
    public AppError {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public static AppError of(ErrorCode code, String message) {
        return new AppError(code, message, List.of());
    }
}
