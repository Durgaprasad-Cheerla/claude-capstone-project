package com.readingshelf.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class BookServiceTest {

    private static final String EMOJI = "😀";
    private static final long FAIL_SAFE_SECONDS = 30;

    // ---- hand-written stubs ----

    private static class InMemoryStore implements BookStore {
        final List<List<Book>> saved = new ArrayList<>();
        int saveCount;

        @Override
        public LoadResult load() {
            throw new UnsupportedOperationException("service must not call load");
        }

        @Override
        public synchronized void save(List<Book> books) throws StorageException {
            saveCount++;
            saved.add(List.copyOf(books));
        }

        synchronized int saves() {
            return saveCount;
        }

        synchronized List<Book> lastSaved() {
            return saved.get(saved.size() - 1);
        }

        @Override
        public void close() {
            throw new AssertionError("service must never close the store");
        }
    }

    private static final class FailingStore extends InMemoryStore {
        volatile boolean healthy;

        @Override
        public synchronized void save(List<Book> books) throws StorageException {
            if (!healthy) {
                saveCount++;
                throw new StorageException(StorageException.Kind.UNWRITABLE, "disk full");
            }
            super.save(books);
        }
    }

    private static final class BlockingStore extends InMemoryStore {
        final CountDownLatch saveEntered = new CountDownLatch(1);
        final CountDownLatch releaseSave = new CountDownLatch(1);

        @Override
        public void save(List<Book> books) throws StorageException {
            saveEntered.countDown();
            try {
                if (!releaseSave.await(FAIL_SAFE_SECONDS, TimeUnit.SECONDS)) {
                    throw new StorageException(StorageException.Kind.UNWRITABLE, "fail-safe timeout");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new StorageException(StorageException.Kind.UNWRITABLE, "interrupted");
            }
            super.save(books);
        }
    }

    private static BookService empty(BookStore store) {
        return new BookService(new LoadResult(List.of(), 1), store);
    }

    private static BookService seeded(BookStore store, ReadingStatus middle) {
        List<Book> books =
                List.of(
                        new Book(1, "Dune", "Frank Herbert", ReadingStatus.TO_READ),
                        new Book(2, "Emma", "Jane Austen", middle),
                        new Book(3, "Ulysses", "James Joyce", ReadingStatus.FINISHED));
        return new BookService(new LoadResult(books, 4), store);
    }

    private static void assertFailure(Result<?> r, ErrorCode code, String message) {
        assertFalse(r.isSuccess());
        assertEquals(code, r.error().code());
        assertEquals(message, r.error().message());
    }

    // ---- FR-01 add ----

    @ParameterizedTest
    @ValueSource(strings = {"TO_READ", "READING", "FINISHED"})
    void addWithEachStatusIsListedAndNextIdIncrements(String token) { // FR-01
        InMemoryStore store = new InMemoryStore();
        BookService svc = new BookService(new LoadResult(List.of(), 7), store);

        Result<Book> r = svc.addBook("Dune", "Frank Herbert", token);

        assertTrue(r.isSuccess());
        Book b = r.value();
        assertEquals(7, b.id());
        assertEquals(ReadingStatus.valueOf(token), b.status());
        assertEquals(List.of(b), svc.list());
        assertEquals(8, svc.addBook("Emma", "Jane Austen", token).value().id());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void addWithNullOrEmptyStatusDefaultsToRead(String status) { // FR-01, FR-04
        BookService svc = empty(new InMemoryStore());
        assertEquals(ReadingStatus.TO_READ, svc.addBook("Dune", "Frank Herbert", status).value().status());
    }

    @Test
    void addStripsTitleAndAuthor() { // FR-02
        Book b = empty(new InMemoryStore()).addBook("  Dune ", " Frank Herbert  ", "READING").value();
        assertEquals("Dune", b.title());
        assertEquals("Frank Herbert", b.author());
    }

    // ---- FR-02 required fields ----

    @Test
    void blankTitleIsRejectedAndNothingSaved() { // FR-02
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        Result<Book> r = svc.addBook("   ", "Frank Herbert", "READING");
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(List.of(new FieldError("title", "Title is required.")), r.error().fieldErrors());
        assertTrue(svc.list().isEmpty());
        assertEquals(0, store.saves());
    }

    @Test
    void blankAuthorIsRejectedAndNothingSaved() { // FR-02
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        Result<Book> r = svc.addBook("Dune", "", "READING");
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(List.of(new FieldError("author", "Author is required.")), r.error().fieldErrors());
        assertTrue(svc.list().isEmpty());
        assertEquals(0, store.saves());
    }

    @Test
    void bothBlankGivesTwoFieldErrors() { // FR-02
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        Result<Book> r = svc.addBook(" ", null, null);
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(
                List.of(
                        new FieldError("title", "Title is required."),
                        new FieldError("author", "Author is required.")),
                r.error().fieldErrors());
        assertTrue(svc.list().isEmpty());
        assertEquals(0, store.saves());
    }

    // ---- FR-03 length ----

    @Test
    void twoHundredCodePointsAcceptedAndTwoHundredOneRejected() { // FR-03
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        assertTrue(svc.addBook("a".repeat(200), "A", "READING").isSuccess());
        assertTrue(svc.addBook(EMOJI.repeat(200), "B", "READING").isSuccess());

        Result<Book> longTitle = svc.addBook("a".repeat(201), "C", "READING");
        assertFailure(longTitle, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals("title", longTitle.error().fieldErrors().get(0).field());
        Result<Book> longEmoji = svc.addBook(EMOJI.repeat(201), "D", "READING");
        assertEquals(ErrorCode.VALIDATION_FAILED, longEmoji.error().code());
        Result<Book> longAuthor = svc.addBook("T", "x".repeat(201), "READING");
        assertEquals("author", longAuthor.error().fieldErrors().get(0).field());
        assertEquals(2, svc.list().size());
        assertEquals(2, store.saves());
    }

    @Test
    void controlCharacterInTitleIsRejected() { // NFR-03
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        Result<Book> r = svc.addBook("Du\tne", "Frank Herbert", "READING");
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals("title", r.error().fieldErrors().get(0).field());
        assertTrue(svc.list().isEmpty());
        assertEquals(0, store.saves());
    }

    // ---- FR-04 status ----

    @Test
    void invalidStatusTokenOnAddGivesStatusFieldError() { // FR-04
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        Result<Book> r = svc.addBook("Dune", "Frank Herbert", "reading");
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(
                List.of(new FieldError("status", BookValidator.STATUS_MESSAGE)), r.error().fieldErrors());
        assertTrue(svc.list().isEmpty());
        assertEquals(0, store.saves());
    }

    // ---- FR-05 duplicates ----

    @Test
    void duplicateIsCaseAndWhitespaceInsensitive() { // FR-05
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        svc.addBook("Dune", "Frank Herbert", "READING");

        Result<Book> r = svc.addBook("  dUNE ", " FRANK herbert", "FINISHED");

        assertFailure(r, ErrorCode.DUPLICATE_BOOK, BookService.DUPLICATE_MESSAGE);
        assertTrue(r.error().fieldErrors().isEmpty());
        assertEquals(1, svc.list().size());
        assertEquals(1, store.saves());
    }

    @Test
    void sameTitleDifferentAuthorIsAccepted() { // FR-05
        BookService svc = empty(new InMemoryStore());
        svc.addBook("Dune", "Frank Herbert", "READING");
        assertTrue(svc.addBook("Dune", "Brian Herbert", "READING").isSuccess());
        assertEquals(2, svc.list().size());
    }

    @Test
    void concurrentIdenticalAddsYieldExactlyOneBook() throws Exception { // FR-05, NFR-03
        final int threads = 16;
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Result<Book>>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(
                        pool.submit(
                                () -> {
                                    ready.countDown();
                                    start.await(FAIL_SAFE_SECONDS, TimeUnit.SECONDS);
                                    return svc.addBook("Dune", "Frank Herbert", "READING");
                                }));
            }
            assertTrue(ready.await(FAIL_SAFE_SECONDS, TimeUnit.SECONDS));
            start.countDown();
            int ok = 0;
            int dup = 0;
            for (Future<Result<Book>> f : futures) {
                Result<Book> r = f.get(FAIL_SAFE_SECONDS, TimeUnit.SECONDS);
                if (r.isSuccess()) {
                    ok++;
                } else if (r.error().code() == ErrorCode.DUPLICATE_BOOK) {
                    dup++;
                }
            }
            assertEquals(1, ok);
            assertEquals(threads - 1, dup);
            assertEquals(1, svc.list().size());
            assertEquals(1, store.saves());
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(FAIL_SAFE_SECONDS, TimeUnit.SECONDS));
        }
    }

    // ---- FR-06 order and snapshot ----

    @Test
    void insertionOrderAndAscendingIdsAreKept() { // FR-06
        BookService svc = empty(new InMemoryStore());
        svc.addBook("Zebra", "Z", "READING");
        svc.addBook("Apple", "A", "READING");
        svc.addBook("Mango", "M", "READING");
        List<Book> books = svc.list();
        assertEquals(List.of("Zebra", "Apple", "Mango"), books.stream().map(Book::title).toList());
        assertEquals(List.of(1L, 2L, 3L), books.stream().map(Book::id).toList());
    }

    @Test
    void listIsImmutableAndEarlierSnapshotIsUnaffected() { // FR-06
        BookService svc = empty(new InMemoryStore());
        svc.addBook("Dune", "Frank Herbert", "READING");
        List<Book> before = svc.list();
        assertThrows(UnsupportedOperationException.class, () -> before.add(before.get(0)));
        assertThrows(UnsupportedOperationException.class, () -> before.remove(0));

        svc.addBook("Emma", "Jane Austen", "READING");
        svc.updateStatus(1, "FINISHED");

        assertEquals(1, before.size());
        assertEquals(ReadingStatus.READING, before.get(0).status());
        assertEquals(2, svc.list().size());
    }

    // ---- FR-07 update status ----

    @ParameterizedTest
    @CsvSource({
        "TO_READ,TO_READ", "TO_READ,READING", "TO_READ,FINISHED",
        "READING,TO_READ", "READING,READING", "READING,FINISHED",
        "FINISHED,TO_READ", "FINISHED,READING", "FINISHED,FINISHED"
    })
    void allNineStatusTransitions(String from, String to) { // FR-07
        InMemoryStore store = new InMemoryStore();
        BookService svc = seeded(store, ReadingStatus.valueOf(from));
        List<Book> before = svc.list();

        Result<Book> r = svc.updateStatus(2, to);

        assertTrue(r.isSuccess());
        assertEquals(new Book(2, "Emma", "Jane Austen", ReadingStatus.valueOf(to)), r.value());
        List<Book> after = svc.list();
        assertEquals(3, after.size());
        assertEquals(before.get(0), after.get(0));
        assertEquals(r.value(), after.get(1));
        assertEquals(before.get(2), after.get(2));
        if (from.equals(to)) {
            assertEquals(0, store.saves());
            assertSame(before, after);
        } else {
            assertEquals(1, store.saves());
            assertEquals(after, store.lastSaved());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {99, 0, -1, Long.MAX_VALUE})
    void unknownIdIsNotFound(long id) { // FR-07
        InMemoryStore store = new InMemoryStore();
        BookService svc = seeded(store, ReadingStatus.READING);
        List<Book> before = svc.list();
        assertFailure(svc.updateStatus(id, "FINISHED"), ErrorCode.BOOK_NOT_FOUND, BookService.NOT_FOUND_MESSAGE);
        assertTrue(svc.updateStatus(id, "FINISHED").error().fieldErrors().isEmpty());
        assertEquals(before, svc.list());
        assertEquals(0, store.saves());
    }

    @Test
    void invalidTokenWithValidIdIsValidationFailed() { // FR-07, FR-04
        InMemoryStore store = new InMemoryStore();
        BookService svc = seeded(store, ReadingStatus.READING);
        Result<Book> r = svc.updateStatus(2, "Finished");
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(
                List.of(new FieldError("status", BookValidator.STATUS_MESSAGE)), r.error().fieldErrors());
        assertEquals(ReadingStatus.READING, svc.list().get(1).status());
        assertEquals(0, store.saves());
    }

    @Test
    void invalidTokenIsCheckedBeforeIdLookup() { // FR-07
        Result<Book> r = seeded(new InMemoryStore(), ReadingStatus.READING).updateStatus(99, "bogus");
        assertEquals(ErrorCode.VALIDATION_FAILED, r.error().code());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void nullOrEmptyTokenOnUpdateIsValidationFailed(String token) { // FR-07, FR-04
        InMemoryStore store = new InMemoryStore();
        BookService svc = seeded(store, ReadingStatus.READING);
        Result<Book> r = svc.updateStatus(2, token);
        assertFailure(r, ErrorCode.VALIDATION_FAILED, BookService.VALIDATION_MESSAGE);
        assertEquals(
                List.of(new FieldError("status", BookValidator.STATUS_MESSAGE)), r.error().fieldErrors());
        assertEquals(0, store.saves());
    }

    // ---- FR-08 / NFR-03 persist before commit ----

    @Test
    void failedAddLeavesStateUnchangedAndDoesNotConsumeId() { // FR-08, NFR-03, FR-10
        FailingStore store = new FailingStore();
        BookService svc = empty(store);
        assertFalse(svc.addBook("Dune", "Frank Herbert", "READING").isSuccess());
        assertTrue(svc.list().isEmpty());
        store.healthy = true;
        assertEquals(1, svc.addBook("Dune", "Frank Herbert", "READING").value().id());
        List<Book> prior = svc.list();

        store.healthy = false;
        Result<Book> failed = svc.addBook("Emma", "Jane Austen", "READING");

        assertFailure(failed, ErrorCode.STORAGE_WRITE_FAILED, BookService.STORAGE_MESSAGE);
        assertTrue(failed.error().fieldErrors().isEmpty());
        assertEquals(prior, svc.list());

        store.healthy = true;
        Result<Book> healed = svc.addBook("Emma", "Jane Austen", "READING");
        assertTrue(healed.isSuccess());
        assertEquals(2, healed.value().id());
        assertEquals(2, svc.list().size());
    }

    @Test
    void failedUpdateLeavesStatusUnchanged() { // FR-08, NFR-03, FR-10
        FailingStore store = new FailingStore();
        BookService svc = seeded(store, ReadingStatus.READING);
        List<Book> prior = svc.list();

        Result<Book> failed = svc.updateStatus(2, "FINISHED");

        assertFailure(failed, ErrorCode.STORAGE_WRITE_FAILED, BookService.STORAGE_MESSAGE);
        assertTrue(failed.error().fieldErrors().isEmpty());
        assertEquals(prior, svc.list());
        assertEquals(ReadingStatus.READING, svc.list().get(1).status());

        store.healthy = true;
        assertTrue(svc.updateStatus(2, "FINISHED").isSuccess());
        assertEquals(ReadingStatus.FINISHED, svc.list().get(1).status());
    }

    @Test
    void lastSavedListEqualsSnapshotAndRebuiltServiceContinues() { // FR-08
        InMemoryStore store = new InMemoryStore();
        BookService svc = empty(store);
        svc.addBook("Dune", "Frank Herbert", "READING");
        assertEquals(svc.list(), store.lastSaved());
        svc.addBook("Emma", "Jane Austen", "TO_READ");
        svc.updateStatus(1, "FINISHED");
        assertEquals(svc.list(), store.lastSaved());

        InMemoryStore store2 = new InMemoryStore();
        BookService rebuilt = new BookService(new LoadResult(store.lastSaved(), 3), store2);
        assertEquals(svc.list(), rebuilt.list());
        Book next = rebuilt.addBook("Ulysses", "James Joyce", "READING").value();
        assertEquals(3, next.id());
        assertEquals(List.of("Dune", "Emma", "Ulysses"), rebuilt.list().stream().map(Book::title).toList());
        assertEquals(3, store.saves());
        assertEquals(1, store2.saves());
    }

    @Test
    void constructionDoesNotTouchTheStore() { // FR-08
        InMemoryStore store = new InMemoryStore();
        seeded(store, ReadingStatus.READING);
        assertEquals(0, store.saves());
    }

    // ---- FR-10 no exception escapes ----

    @Test
    void everyFailurePathReturnsFailureResult() { // FR-10
        FailingStore store = new FailingStore();
        BookService svc = seeded(store, ReadingStatus.READING);
        List<Result<Book>> results =
                List.of(
                        svc.addBook(null, null, null),
                        svc.addBook("Dune", "Frank Herbert", "x"),
                        svc.addBook("Dune", "Frank Herbert", "READING"),
                        svc.addBook("New", "Author", "READING"),
                        svc.updateStatus(1, null),
                        svc.updateStatus(42, "READING"),
                        svc.updateStatus(1, "READING"));
        List<ErrorCode> codes =
                List.of(
                        ErrorCode.VALIDATION_FAILED,
                        ErrorCode.VALIDATION_FAILED,
                        ErrorCode.DUPLICATE_BOOK,
                        ErrorCode.STORAGE_WRITE_FAILED,
                        ErrorCode.VALIDATION_FAILED,
                        ErrorCode.BOOK_NOT_FOUND,
                        ErrorCode.STORAGE_WRITE_FAILED);
        for (int i = 0; i < results.size(); i++) {
            AppError e = results.get(i).error();
            assertEquals(codes.get(i), e.code(), "case " + i);
        }
    }

    // ---- NFR-05 / F-06 reads do not block on a save ----

    @Test
    void listDoesNotBlockWhileSaveIsInProgress() throws Exception { // NFR-05, F-06
        BlockingStore store = new BlockingStore();
        BookService svc = empty(store);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Result<Book>> writer = pool.submit(() -> svc.addBook("Dune", "Frank Herbert", "READING"));
            assertTrue(store.saveEntered.await(FAIL_SAFE_SECONDS, TimeUnit.SECONDS));

            Future<List<Book>> reader = pool.submit(svc::list);
            List<Book> during = reader.get(FAIL_SAFE_SECONDS, TimeUnit.SECONDS);
            assertTrue(during.isEmpty(), "reader must see the old snapshot while save is blocked");
            assertFalse(writer.isDone());

            store.releaseSave.countDown();
            Result<Book> added = writer.get(FAIL_SAFE_SECONDS, TimeUnit.SECONDS);
            assertTrue(added.isSuccess());
            assertEquals(List.of(added.value()), svc.list());
        } finally {
            store.releaseSave.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(FAIL_SAFE_SECONDS, TimeUnit.SECONDS));
        }
    }
}
