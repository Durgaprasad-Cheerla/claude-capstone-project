package com.readingshelf.storage;

/** Storage failure classified by {@link Kind}. */
public final class StorageException extends Exception {

    public enum Kind {
        UNREADABLE,
        CORRUPT,
        UNWRITABLE,
        IN_USE
    }

    private static final long serialVersionUID = 1L;

    private final Kind kind;

    public StorageException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public StorageException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
