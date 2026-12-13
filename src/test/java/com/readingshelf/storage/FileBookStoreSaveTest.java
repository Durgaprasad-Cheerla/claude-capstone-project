package com.readingshelf.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// Traces: FR-08, NFR-03 (atomic save, retry), NFR-05 (coarse 1,000-book timing), NFR-06, FR-09.
class FileBookStoreSaveTest {

    private static final Book A = new Book(1, "Dune", "Frank Herbert", ReadingStatus.TO_READ);
    private static final Book B = new Book(2, "Emma", "Jane Austen", ReadingStatus.READING);
    private static final Book C = new Book(3, "Ulysses", "James Joyce", ReadingStatus.FINISHED);

    @TempDir Path tmp;

    private final List<FileBookStore> stores = new ArrayList<>();
    private final List<Long> sleeps = new ArrayList<>();

    @AfterEach
    void closeStores() {
        stores.forEach(FileBookStore::close);
    }

    private FileBookStore store(Path p) {
        FileBookStore s = new FileBookStore(p);
        stores.add(s);
        return s;
    }

    private FileBookStore store(Path p, FileMover mover) {
        FileBookStore s = new FileBookStore(p, mover, sleeps::add);
        stores.add(s);
        return s;
    }

    /** Fails the first {@code failures} calls, then delegates to the default mover. */
    private static final class ScriptedMover implements FileMover {
        private final int failures;
        final AtomicInteger calls = new AtomicInteger();

        ScriptedMover(int failures) {
            this.failures = failures;
        }

        @Override
        public void move(Path source, Path target) throws IOException {
            if (calls.incrementAndGet() <= failures) {
                throw new AccessDeniedException(source.toString());
            }
            FileMover.DEFAULT.move(source, target);
        }
    }

    private static Set<String> names(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString())
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    @Test
    void saveThenNewStoreLoadsSameBooksInOrder() throws Exception {
        Path data = tmp.resolve("books.dat");
        List<Book> books = List.of(C, A, B);
        FileBookStore s = store(data);
        s.load();
        s.save(books);
        s.close();
        LoadResult r = store(data).load();
        assertEquals(books, r.books());
        assertEquals(4, r.nextId());
    }

    @Test
    void saveEmptyListWritesValidFileThatReloadsEmpty() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data);
        s.load();
        s.save(List.of());
        assertTrue(Files.isRegularFile(data));
        s.close();
        LoadResult r = store(data).load();
        assertTrue(r.books().isEmpty());
        assertEquals(1, r.nextId());
    }

    @Test
    void saveOverwritesExistingFile() throws Exception {
        Path data = tmp.resolve("books.dat");
        Files.write(data, BookFileCodec.encode(List.of(A)));
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A, B));
        s.close();
        assertEquals(List.of(A, B), store(data).load().books());
    }

    @Test
    void savedBytesEqualCodecEncode() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A, B, C));
        assertArrayEquals(BookFileCodec.encode(List.of(A, B, C)), Files.readAllBytes(data));
    }

    @Test
    void noTmpFileRemainsAfterSuccessfulSave() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A));
        assertEquals(Set.of("books.dat", "books.dat.lock"), names(tmp));
    }

    @Test
    void staleTmpFileIsOverwrittenBySave() throws Exception {
        Path data = tmp.resolve("books.dat");
        Files.write(tmp.resolve("books.dat.tmp"), new byte[5000]);
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A));
        assertArrayEquals(BookFileCodec.encode(List.of(A)), Files.readAllBytes(data));
        assertFalse(Files.exists(tmp.resolve("books.dat.tmp")));
    }

    @Test
    void transientMoveFailureIsRetriedAndSucceeds() throws Exception {
        Path data = tmp.resolve("books.dat");
        ScriptedMover mover = new ScriptedMover(2);
        FileBookStore s = store(data, mover);
        s.load();
        s.save(List.of(A, B));
        assertEquals(3, mover.calls.get());
        assertEquals(List.of(50L, 100L), sleeps);
        assertArrayEquals(BookFileCodec.encode(List.of(A, B)), Files.readAllBytes(data));
        assertEquals(Set.of("books.dat", "books.dat.lock"), names(tmp));
    }

    @Test
    void moveFailureOnLastRetrySucceeds() throws Exception {
        Path data = tmp.resolve("books.dat");
        ScriptedMover mover = new ScriptedMover(3);
        FileBookStore s = store(data, mover);
        s.load();
        s.save(List.of(A));
        assertEquals(4, mover.calls.get());
        assertEquals(List.of(50L, 100L, 200L), sleeps);
        assertEquals(List.of(A), reloadAfterClose(s, data).books());
    }

    private LoadResult reloadAfterClose(FileBookStore s, Path data) throws Exception {
        s.close();
        return store(data).load();
    }

    @Test
    void persistentMoveFailureThrowsUnwritableAfterFourAttempts() throws Exception {
        Path data = tmp.resolve("books.dat");
        ScriptedMover mover = new ScriptedMover(Integer.MAX_VALUE);
        FileBookStore s = store(data, mover);
        s.load();
        StorageException e = assertThrows(StorageException.class, () -> s.save(List.of(A)));
        assertEquals(StorageException.Kind.UNWRITABLE, e.kind());
        assertNotNull(e.getCause());
        assertEquals(4, mover.calls.get());
        assertEquals(List.of(50L, 100L, 200L), sleeps);
        assertFalse(e.getMessage().contains(tmp.toString()));
        assertFalse(e.getMessage().contains("books.dat"));
    }

    @Test
    void failedSaveLeavesPreviousBooksDatBytesIdentical() throws Exception {
        Path data = tmp.resolve("books.dat");
        AtomicReference<FileMover> behaviour = new AtomicReference<>(FileMover.DEFAULT);
        AtomicInteger failingCalls = new AtomicInteger();
        FileMover switchable =
                (src, dst) -> {
                    if (behaviour.get() == FileMover.DEFAULT) {
                        FileMover.DEFAULT.move(src, dst);
                    } else {
                        failingCalls.incrementAndGet();
                        throw new AccessDeniedException(src.toString());
                    }
                };
        FileBookStore s = store(data, switchable);
        s.load();
        s.save(List.of(A, B));
        byte[] bytes = Files.readAllBytes(data);
        FileTime mtime = Files.getLastModifiedTime(data);

        behaviour.set((src, dst) -> {});
        assertEquals(StorageException.Kind.UNWRITABLE,
                assertThrows(StorageException.class, () -> s.save(List.of(A, B, C))).kind());

        assertArrayEquals(bytes, Files.readAllBytes(data));
        assertEquals(mtime, Files.getLastModifiedTime(data));
        assertEquals(List.of(A, B), BookFileCodec.decode(Files.readAllBytes(data)).books());
        assertEquals(4, failingCalls.get());
        assertEquals(List.of(50L, 100L, 200L), sleeps);
        assertFalse(Files.exists(tmp.resolve("books.dat.tmp")));
    }

    @Test
    void failedSaveOnFreshStoreLeavesNoBooksDatAndNoTmp() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data, new ScriptedMover(Integer.MAX_VALUE));
        s.load();
        assertThrows(StorageException.class, () -> s.save(List.of(A)));
        assertEquals(Set.of("books.dat.lock"), names(tmp));
    }

    @Test
    void tmpWriteFailureIsRetriedAndReportedUnwritable() throws Exception {
        Path data = tmp.resolve("books.dat");
        Files.write(data, BookFileCodec.encode(List.of(A)));
        byte[] before = Files.readAllBytes(data);
        // A non-empty directory named books.dat.tmp cannot be opened as a file nor deleted.
        Path blocker = tmp.resolve("books.dat.tmp");
        Files.createDirectory(blocker);
        Files.write(blocker.resolve("keep"), new byte[] {1});
        ScriptedMover mover = new ScriptedMover(0);
        FileBookStore s = store(data, mover);
        s.load();
        StorageException e = assertThrows(StorageException.class, () -> s.save(List.of(A, B)));
        assertEquals(StorageException.Kind.UNWRITABLE, e.kind());
        assertEquals(List.of(50L, 100L, 200L), sleeps);
        assertEquals(0, mover.calls.get());
        assertArrayEquals(before, Files.readAllBytes(data));
    }

    @Test
    void saveBeforeLoadThrowsIllegalState() throws Exception {
        FileBookStore s = store(tmp.resolve("books.dat"));
        assertThrows(IllegalStateException.class, () -> s.save(List.of(A)));
        assertEquals(Set.of(), names(tmp));
    }

    @Test
    void saveAfterCloseThrowsIllegalState() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A));
        s.close();
        byte[] bytes = Files.readAllBytes(data);
        FileTime mtime = Files.getLastModifiedTime(data);
        Set<String> before = names(tmp);
        assertThrows(IllegalStateException.class, () -> s.save(List.of(A, B)));
        assertArrayEquals(bytes, Files.readAllBytes(data));
        assertEquals(mtime, Files.getLastModifiedTime(data));
        assertEquals(before, names(tmp));
    }

    @Test
    void interruptedBackoffRestoresInterruptFlagAndThrowsUnwritable() throws Exception {
        Path data = tmp.resolve("books.dat");
        ScriptedMover mover = new ScriptedMover(Integer.MAX_VALUE);
        FileBookStore s =
                new FileBookStore(
                        data,
                        mover,
                        ms -> {
                            throw new InterruptedException("test");
                        });
        stores.add(s);
        s.load();
        try {
            StorageException e = assertThrows(StorageException.class, () -> s.save(List.of(A)));
            assertEquals(StorageException.Kind.UNWRITABLE, e.kind());
            assertNotNull(e.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            assertTrue(Thread.interrupted()); // clears the flag for later tests
        }
        assertFalse(Thread.currentThread().isInterrupted());
        assertEquals(1, mover.calls.get());
        assertEquals(Set.of("books.dat.lock"), names(tmp));
    }

    @Test
    void saveDoesNotTouchLockFileOrAllowSecondInstance() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore s = store(data);
        s.load();
        s.save(List.of(A));
        StorageException e = assertThrows(StorageException.class, () -> store(data).load());
        assertEquals(StorageException.Kind.IN_USE, e.kind());
        assertEquals(0, Files.size(tmp.resolve("books.dat.lock")));
    }

    @Test
    void saveOfOneThousandBooksIsFastAndReloads() throws Exception {
        Path data = tmp.resolve("books.dat");
        List<Book> books = new ArrayList<>();
        for (int i = 1; i <= 1000; i++) {
            books.add(new Book(i, "Title " + i, "Author " + i, ReadingStatus.TO_READ));
        }
        FileBookStore s = store(data);
        s.load();
        assertTimeout(Duration.ofMillis(1000), () -> s.save(books));
        s.close();
        assertEquals(1000, store(data).load().books().size());
    }
}
