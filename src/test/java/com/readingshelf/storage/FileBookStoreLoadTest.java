package com.readingshelf.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

// Traces: FR-08, FR-09 (single instance), FR-11 (strict load), NFR-03, NFR-06.
class FileBookStoreLoadTest {

    private static final FileTime OLD = FileTime.fromMillis(1577836800000L); // 2020-01-01
    private static final String H = BookFileCodec.HEADER;

    @TempDir Path tmp;

    private final List<FileBookStore> stores = new ArrayList<>();

    @AfterEach
    void closeStores() {
        stores.forEach(FileBookStore::close);
    }

    private FileBookStore newStore(Path p) {
        FileBookStore s = new FileBookStore(p);
        stores.add(s);
        return s;
    }

    private record Snapshot(byte[] bytes, FileTime modified) {}

    private static Snapshot snapshot(Path p) throws IOException {
        return new Snapshot(Files.readAllBytes(p), Files.getLastModifiedTime(p));
    }

    private static void assertUnchanged(Snapshot before, Path p) throws IOException {
        Snapshot after = snapshot(p);
        assertArrayEquals(before.bytes(), after.bytes());
        assertEquals(before.modified(), after.modified());
    }

    private static Path writeOld(Path p, byte[] data) throws IOException {
        Files.write(p, data);
        Files.setLastModifiedTime(p, OLD);
        return p;
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static Set<String> names(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }

    @Test
    void missingFileLoadsEmptyWithoutCreatingDataFile() throws Exception {
        Path data = tmp.resolve("books.dat");
        LoadResult r = newStore(data).load();
        assertTrue(r.books().isEmpty());
        assertEquals(1, r.nextId());
        assertFalse(Files.exists(data));
        assertTrue(Files.exists(tmp.resolve("books.dat.lock")));
        assertTrue(Files.isDirectory(tmp));
    }

    @Test
    void missingNestedDirectoryIsCreatedButDataFileIsNot() throws Exception {
        Path data = tmp.resolve("a").resolve("b").resolve("books.dat");
        LoadResult r = newStore(data).load();
        assertEquals(1, r.nextId());
        assertTrue(Files.isDirectory(data.getParent()));
        assertFalse(Files.exists(data));
    }

    @Test
    void validFileLoadsInOrderAndIsUnchanged() throws Exception {
        List<Book> books =
                List.of(
                        new Book(5, "Zebra", "Ann", ReadingStatus.FINISHED),
                        new Book(2, "Apple", "Bob", ReadingStatus.TO_READ));
        Path data = writeOld(tmp.resolve("books.dat"), BookFileCodec.encode(books));
        Snapshot before = snapshot(data);
        LoadResult r = newStore(data).load();
        assertEquals(books, r.books());
        assertEquals(6, r.nextId());
        assertUnchanged(before, data);
    }

    static Stream<byte[]> corruptContents() {
        return Stream.of(
                new byte[0],
                b("WRONG HEADER\n"),
                b(H),
                b(H + "\r\n"),
                concat(b(H + "\n1\tTO_READ\t"), new byte[] {(byte) 0xC3, (byte) 0x28}, b("\tA\n")),
                b(H + "\nx\tTO_READ\tT\tA\n"),
                b(H + "\n1\tTO_READ\tT\tA\n1\tREADING\tU\tB\n"),
                b(H + "\n1\tBOGUS\tT\tA\n"),
                b(H + "\n1\tTO_READ\t%ZZ\tA\n"),
                b(H + "\n1\tTO_READ\tT\tA\n2\tREADING\tt\ta\n"),
                b(H + "\n1\tTO_READ\tT\n"));
    }

    private static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n];
        int o = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, o, p.length);
            o += p.length;
        }
        return out;
    }

    @ParameterizedTest
    @MethodSource("corruptContents")
    void corruptFileIsRejectedAndUnchanged(byte[] content) throws Exception {
        Path data = writeOld(tmp.resolve("books.dat"), content);
        Snapshot before = snapshot(data);
        StorageException e =
                assertThrows(StorageException.class, () -> newStore(data).load());
        assertEquals(StorageException.Kind.CORRUPT, e.kind());
        assertUnchanged(before, data);
    }

    @Test
    void secondStoreOnSamePathIsInUseAndFirstKeepsLock() throws Exception {
        byte[] content = BookFileCodec.encode(List.of(new Book(1, "T", "A", ReadingStatus.READING)));
        Path data = writeOld(tmp.resolve("books.dat"), content);
        Snapshot before = snapshot(data);
        FileBookStore first = newStore(data);
        first.load();
        StorageException e =
                assertThrows(StorageException.class, () -> newStore(data).load());
        assertEquals(StorageException.Kind.IN_USE, e.kind());
        assertUnchanged(before, data);
        // first still holds the lock: a further attempt is still refused
        assertEquals(
                StorageException.Kind.IN_USE,
                assertThrows(StorageException.class, () -> newStore(data).load()).kind());
    }

    @Test
    void closeReleasesLockAndIsIdempotent() throws Exception {
        Path data = tmp.resolve("books.dat");
        FileBookStore first = newStore(data);
        first.load();
        first.close();
        first.close();
        assertEquals(1, newStore(data).load().nextId());
        newStore(tmp.resolve("other.dat")).close(); // close without load is safe
    }

    @Test
    void parentThatIsARegularFileIsUnwritableAndHoldsNoLock() throws Exception {
        Path blocker = writeOld(tmp.resolve("blocker"), b("keep"));
        Snapshot before = snapshot(blocker);
        Path data = blocker.resolve("books.dat");
        StorageException e =
                assertThrows(StorageException.class, () -> newStore(data).load());
        assertEquals(StorageException.Kind.UNWRITABLE, e.kind());
        assertUnchanged(before, blocker);
        Path good = tmp.resolve("ok").resolve("books.dat");
        assertEquals(1, newStore(good).load().nextId());
    }

    @Test
    void dataPathThatIsADirectoryIsUnreadable() throws Exception {
        Path data = tmp.resolve("books.dat");
        Files.createDirectory(data);
        StorageException e =
                assertThrows(StorageException.class, () -> newStore(data).load());
        assertEquals(StorageException.Kind.UNREADABLE, e.kind());
        assertTrue(Files.isDirectory(data));
        try (Stream<Path> s = Files.list(data)) {
            assertEquals(0, s.count());
        }
    }

    // T-07 deletes this test when save() is implemented.
    @Test
    void saveIsNotYetImplemented() {
        assertThrows(UnsupportedOperationException.class, () -> newStore(tmp.resolve("books.dat")).save(List.of()));
    }

    @Test
    void secondLoadOnSameInstanceThrowsIllegalState() throws Exception {
        FileBookStore s = newStore(tmp.resolve("books.dat"));
        s.load();
        assertThrows(IllegalStateException.class, s::load);
    }

    @Test
    void noProbeFileRemainsAfterSuccessOrFailure() throws Exception {
        Path ok = tmp.resolve("ok");
        Path okData = ok.resolve("books.dat");
        Files.createDirectories(ok);
        Files.write(okData, BookFileCodec.encode(List.of()));
        newStore(okData).load();
        assertEquals(Set.of("books.dat", "books.dat.lock"), names(ok));

        Path bad = tmp.resolve("bad");
        Files.createDirectories(bad);
        Files.write(bad.resolve("books.dat"), b("garbage"));
        assertThrows(StorageException.class, () -> newStore(bad.resolve("books.dat")).load());
        assertEquals(Set.of("books.dat", "books.dat.lock"), names(bad));
    }
}
