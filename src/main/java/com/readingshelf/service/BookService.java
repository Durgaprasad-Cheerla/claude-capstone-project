package com.readingshelf.service;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.Book;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import com.readingshelf.domain.Result;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Business rules for the shelf. Mutations are serialized by a lock and are persisted before they
 * are committed to the in-memory snapshot; reads use a volatile immutable snapshot with no lock and
 * no I/O. Knows nothing about HTTP and never closes the store.
 */
public final class BookService {

    public static final String VALIDATION_MESSAGE = "Please correct the highlighted fields.";
    public static final String DUPLICATE_MESSAGE =
            "A book with this title and author is already on your shelf.";
    public static final String NOT_FOUND_MESSAGE = "That book was not found.";
    public static final String STORAGE_MESSAGE =
            "Your change could not be saved, so it was not applied. "
                    + "Check that the data folder is writable and try again.";

    private record State(List<Book> books, long nextId) {}

    private final BookStore store;
    private final ReentrantLock lock = new ReentrantLock();
    private volatile State state;

    public BookService(LoadResult initial, BookStore store) {
        Objects.requireNonNull(initial, "initial");
        this.store = Objects.requireNonNull(store, "store");
        this.state = new State(List.copyOf(initial.books()), initial.nextId());
    }

    /** Immutable snapshot in insertion order. No lock, no I/O. */
    public List<Book> list() {
        return state.books();
    }

    public Result<Book> addBook(String title, String author, String status) {
        ValidationResult v = BookValidator.validate(title, author, status);
        if (!v.isValid()) {
            return Result.failure(new AppError(ErrorCode.VALIDATION_FAILED, VALIDATION_MESSAGE, v.errors()));
        }
        String key = BookValidator.duplicateKey(v.title(), v.author());
        lock.lock();
        try {
            State current = state;
            for (Book b : current.books()) {
                if (BookValidator.duplicateKey(b.title(), b.author()).equals(key)) {
                    return Result.failure(AppError.of(ErrorCode.DUPLICATE_BOOK, DUPLICATE_MESSAGE));
                }
            }
            Book book = new Book(current.nextId(), v.title(), v.author(), v.status());
            List<Book> next = new ArrayList<>(current.books());
            next.add(book);
            List<Book> immutable = List.copyOf(next);
            try {
                store.save(immutable);
            } catch (StorageException e) {
                return Result.failure(AppError.of(ErrorCode.STORAGE_WRITE_FAILED, STORAGE_MESSAGE));
            }
            state = new State(immutable, current.nextId() + 1);
            return Result.success(book);
        } finally {
            lock.unlock();
        }
    }

    public Result<Book> updateStatus(long id, String statusToken) {
        Optional<ReadingStatus> parsed = ReadingStatus.parse(statusToken);
        if (parsed.isEmpty()) {
            return Result.failure(
                    new AppError(
                            ErrorCode.VALIDATION_FAILED,
                            VALIDATION_MESSAGE,
                            List.of(new FieldError("status", BookValidator.STATUS_MESSAGE))));
        }
        ReadingStatus target = parsed.get();
        lock.lock();
        try {
            State current = state;
            List<Book> books = current.books();
            int index = -1;
            for (int i = 0; i < books.size(); i++) {
                if (books.get(i).id() == id) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                return Result.failure(AppError.of(ErrorCode.BOOK_NOT_FOUND, NOT_FOUND_MESSAGE));
            }
            Book existing = books.get(index);
            if (existing.status() == target) {
                return Result.success(existing);
            }
            Book updated = new Book(existing.id(), existing.title(), existing.author(), target);
            List<Book> next = new ArrayList<>(books);
            next.set(index, updated);
            List<Book> immutable = List.copyOf(next);
            try {
                store.save(immutable);
            } catch (StorageException e) {
                return Result.failure(AppError.of(ErrorCode.STORAGE_WRITE_FAILED, STORAGE_MESSAGE));
            }
            state = new State(immutable, current.nextId());
            return Result.success(updated);
        } finally {
            lock.unlock();
        }
    }
}
