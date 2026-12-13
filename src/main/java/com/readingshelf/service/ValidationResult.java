package com.readingshelf.service;

import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import java.util.List;

/**
 * Outcome of validating a book form. {@code title} and {@code author} are the stripped values
 * (never null); {@code status} is the parsed value, or null when the token was invalid.
 */
public record ValidationResult(
        String title, String author, ReadingStatus status, List<FieldError> errors) {

    public ValidationResult {
        errors = List.copyOf(errors);
    }

    public boolean isValid() {
        return errors.isEmpty();
    }
}
