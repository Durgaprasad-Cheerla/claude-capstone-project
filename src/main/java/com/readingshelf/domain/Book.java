package com.readingshelf.domain;

import java.util.Objects;

/** Immutable book. Validation of content is the validator's job, not this record's. */
public record Book(long id, String title, String author, ReadingStatus status) {
    public Book {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(status, "status");
    }
}
