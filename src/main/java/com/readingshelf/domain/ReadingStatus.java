package com.readingshelf.domain;

import java.util.Optional;

/** Reading status of a book. Form tokens are the enum names; labels are for display. */
public enum ReadingStatus {
    TO_READ("To Read"),
    READING("Reading"),
    FINISHED("Finished");

    private final String label;

    ReadingStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Strict parse: exact, case-sensitive, untrimmed token; empty for null or unknown. */
    public static Optional<ReadingStatus> parse(String token) {
        if (token == null) {
            return Optional.empty();
        }
        for (ReadingStatus s : values()) {
            if (s.name().equals(token)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }
}
