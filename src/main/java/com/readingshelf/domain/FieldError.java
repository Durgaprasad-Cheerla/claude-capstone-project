package com.readingshelf.domain;

import java.util.Objects;

/** A validation message tied to one form field (title, author or status). */
public record FieldError(String field, String message) {
    public FieldError {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(message, "message");
    }
}
