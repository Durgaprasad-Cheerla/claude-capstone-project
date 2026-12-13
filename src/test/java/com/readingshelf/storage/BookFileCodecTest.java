package com.readingshelf.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

// Traces: FR-08 (persistence format), FR-11 (strict load refuses bad data), NFR-03 (reliability).
class BookFileCodecTest {

    private static final String H = BookFileCodec.HEADER;

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** Header plus the given record lines, each LF-terminated. */
    private static byte[] file(String... records) {
        StringBuilder sb = new StringBuilder(H).append('\n');
        for (String r : records) {
            sb.append(r).append('\n');
        }
        return bytes(sb.toString());
    }

    private static StorageException corrupt(byte[] data) {
        StorageException e = assertThrows(StorageException.class, () -> BookFileCodec.decode(data));
        assertEquals(StorageException.Kind.CORRUPT, e.kind());
        assertNotNull(e.getMessage());
        return e;
    }

    private static StorageException corruptRecord(String record) {
        return corrupt(file(record));
    }

    private static Book book(long id, String title, String author, ReadingStatus s) {
        return new Book(id, title, author, s);
    }

    private static void assertRoundTrips(List<Book> books) throws StorageException {
        LoadResult r = BookFileCodec.decode(BookFileCodec.encode(books));
        assertEquals(books, r.books());
    }

    // ---- round trip ----

    @Test
    void roundTripPreservesOrderAndAllFields() throws StorageException {
        List<Book> books =
                List.of(
                        book(5, "Zebra", "Ann", ReadingStatus.FINISHED),
                        book(2, "Apple", "Bob", ReadingStatus.TO_READ),
                        book(9, "Mango", "Cy", ReadingStatus.READING));
        assertRoundTrips(books);
    }

    @Test
    void roundTripPreservesUnicodeAndEmoji() throws StorageException {
        assertRoundTrips(
                List.of(
                        book(1, "Café 日本語", "Zoë", ReadingStatus.TO_READ),
                        book(2, "Emoji 😀 book", "😀", ReadingStatus.READING)));
    }

    @Test
    void roundTripPreservesQuotesAndHtmlSpecials() throws StorageException {
        assertRoundTrips(
                List.of(
                        book(
                                1,
                                "\"Quoted\" & 'single' <b>tag</b>",
                                "A & B <c> \"d\"",
                                ReadingStatus.TO_READ)));
    }

    @Test
    void roundTripPreservesPlusAndPercentCharacters() throws StorageException {
        assertRoundTrips(
                List.of(book(1, "C++ 100% a+b %41", "x+y %zz", ReadingStatus.FINISHED)));
    }

    @Test
    void roundTripPreservesTwoHundredCodePointValue() throws StorageException {
        String max = "😀".repeat(200);
        assertRoundTrips(List.of(book(1, max, "a".repeat(200), ReadingStatus.TO_READ)));
    }

    @Test
    void roundTripOfEmptyListIsHeaderOnly() throws StorageException {
        byte[] encoded = BookFileCodec.encode(List.of());
        assertArrayEquals(bytes(H + "\n"), encoded);
        assertTrue(BookFileCodec.decode(encoded).books().isEmpty());
    }

    @Test
    void encodeProducesExactKnownBytes() {
        byte[] encoded =
                BookFileCodec.encode(
                        List.of(
                                book(1, "Dune", "Frank Herbert", ReadingStatus.TO_READ),
                                book(2, "Café & Co", "Zoë", ReadingStatus.FINISHED)));
        String expected =
                "READING-SHELF-DATA v1\n"
                        + "1\tTO_READ\tDune\tFrank+Herbert\n"
                        + "2\tFINISHED\tCaf%C3%A9+%26+Co\tZo%C3%AB\n";
        assertArrayEquals(expected.getBytes(StandardCharsets.US_ASCII), encoded);
    }

    @Test
    void encodedTabAndNewlineInValuesStayEscapedOnOneLine() {
        String s = new String(BookFileCodec.encode(List.of(book(1, "a\tb", "c\nd", ReadingStatus.TO_READ))),
                StandardCharsets.UTF_8);
        assertEquals(H + "\n1\tTO_READ\ta%09b\tc%0Ad\n", s);
    }

    // ---- next id ----

    @Test
    void nextIdIsOneForHeaderOnlyFile() throws StorageException {
        LoadResult r = BookFileCodec.decode(file());
        assertEquals(1L, r.nextId());
        assertTrue(r.books().isEmpty());
    }

    @Test
    void nextIdIsMaxPlusOneForNonContiguousIdsAndOrderIsKept() throws StorageException {
        LoadResult r = BookFileCodec.decode(file("7\tTO_READ\tA\tx", "3\tREADING\tB\ty", "12\tFINISHED\tC\tz"));
        assertEquals(13L, r.nextId());
        assertEquals(List.of(7L, 3L, 12L), r.books().stream().map(Book::id).toList());
        assertEquals(ReadingStatus.READING, r.books().get(1).status());
    }

    @Test
    void idLeavingNoRoomForNextIdIsCorrupt() {
        corruptRecord(Long.MAX_VALUE + "\tTO_READ\tA\tx");
    }

    // ---- rule 1: 0 bytes ----

    @Test
    void zeroByteInputIsCorrupt() {
        corrupt(new byte[0]);
    }

    // ---- rule 2: UTF-8 ----

    @Test
    void malformedUtf8IsCorrupt() {
        byte[] head = bytes(H + "\n1\tTO_READ\tA\tx");
        byte[] data = new byte[head.length + 2];
        System.arraycopy(head, 0, data, 0, head.length);
        data[head.length] = (byte) 0xC3; // truncated sequence
        data[head.length + 1] = '\n';
        corrupt(data);
    }

    @Test
    void invalidByteFFIsCorrupt() {
        corrupt(new byte[] {(byte) 0xFF, (byte) 0xFE, '\n'});
    }

    @Test
    void leadingByteOrderMarkIsCorrupt() {
        byte[] body = file();
        byte[] data = new byte[body.length + 3];
        data[0] = (byte) 0xEF;
        data[1] = (byte) 0xBB;
        data[2] = (byte) 0xBF;
        System.arraycopy(body, 0, data, 3, body.length);
        corrupt(data);
    }

    // ---- rule 3: header ----

    @ParameterizedTest
    @ValueSource(
            strings = {
                "NOT-A-HEADER",
                "READING-SHELF-DATA v2",
                "reading-shelf-data v1",
                "READING-SHELF-DATA v1 ",
                " READING-SHELF-DATA v1",
                ""
            })
    void wrongHeaderLineIsCorrupt(String header) {
        corrupt(bytes(header + "\n1\tTO_READ\tA\tx\n"));
    }

    @Test
    void recordLineWhereHeaderShouldBeIsCorrupt() {
        corrupt(bytes("1\tTO_READ\tA\tx\n"));
    }

    // ---- rule 4: line endings ----

    @Test
    void carriageReturnLineEndingsAreCorrupt() {
        corrupt(bytes(H + "\r\n1\tTO_READ\tA\tx\r\n"));
    }

    @Test
    void strayCarriageReturnInRecordIsCorrupt() {
        corruptRecord("1\tTO_READ\tA\r\tx");
    }

    @Test
    void missingFinalLineFeedIsCorrupt() {
        corrupt(bytes(H + "\n1\tTO_READ\tA\tx"));
    }

    @Test
    void headerWithoutFinalLineFeedIsCorrupt() {
        corrupt(bytes(H));
    }

    // ---- rule 5: field count ----

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "1",
                "1\tTO_READ\tA",
                "1\tTO_READ\tA\tx\textra",
                "1\tTO_READ\tA\tx\t",
                "1 TO_READ A x"
            })
    void wrongFieldCountOrBlankLineIsCorrupt(String record) {
        corruptRecord(record);
    }

    @Test
    void blankLineBetweenRecordsIsCorrupt() {
        corrupt(file("1\tTO_READ\tA\tx", "", "2\tTO_READ\tB\ty"));
    }

    @Test
    void trailingBlankLineAfterLastRecordIsCorrupt() {
        corrupt(bytes(H + "\n1\tTO_READ\tA\tx\n\n"));
    }

    // ---- rule 6: id ----

    @ParameterizedTest
    @ValueSource(
            strings = {
                "0",
                "-1",
                "+1",
                "abc",
                "1a",
                " 1",
                "1 ",
                "",
                "1.5",
                "9223372036854775808",
                "99999999999999999999",
                "١"
            })
    void invalidIdIsCorrupt(String id) {
        corruptRecord(id + "\tTO_READ\tA\tx");
    }

    @Test
    void duplicateIdIsCorrupt() {
        corrupt(file("1\tTO_READ\tA\tx", "1\tREADING\tB\ty"));
    }

    @Test
    void largeIdJustBelowLongMaxIsAcceptedAndNextIdIsLongMax() throws StorageException {
        LoadResult r = BookFileCodec.decode(file((Long.MAX_VALUE - 1) + "\tTO_READ\tA\tx"));
        assertEquals(Long.MAX_VALUE, r.nextId());
    }

    // ---- rule 7: status ----

    @ParameterizedTest
    @ValueSource(strings = {"To Read", "to_read", "Reading", "reading", "DONE", "", " TO_READ", "TO_READ "})
    void statusThatIsNotExactEnumNameIsCorrupt(String status) {
        corruptRecord("1\t" + status + "\tA\tx");
    }

    @ParameterizedTest
    @ValueSource(strings = {"TO_READ", "READING", "FINISHED"})
    void everyStatusNameIsAccepted(String status) throws StorageException {
        LoadResult r = BookFileCodec.decode(file("1\t" + status + "\tA\tx"));
        assertEquals(ReadingStatus.valueOf(status), r.books().get(0).status());
    }

    // ---- rule 8: field encoding ----

    @ParameterizedTest
    @ValueSource(strings = {"%", "%4", "%zz", "abc%", "a%G1b"})
    void malformedPercentEscapeIsCorrupt(String field) {
        corruptRecord("1\tTO_READ\t" + field + "\tx");
        corruptRecord("1\tTO_READ\tA\t" + field);
    }

    @Test
    void lowercaseHexEscapesAreNonCanonicalAndCorrupt() {
        corruptRecord("1\tTO_READ\tCaf%c3%a9\tx");
    }

    @Test
    void rawNonAsciiFieldIsNonCanonicalAndCorrupt() {
        corruptRecord("1\tTO_READ\tCafé\tx");
        corruptRecord("1\tTO_READ\tA\tZoë");
    }

    @Test
    void unnecessarilyEscapedFieldIsNonCanonicalAndCorrupt() {
        corruptRecord("1\tTO_READ\t%41\tx");
    }

    @Test
    void spaceWrittenAsPercentTwentyIsNonCanonicalAndCorrupt() {
        corruptRecord("1\tTO_READ\tA%20B\tx");
    }

    @Test
    void invalidUtf8InsideEscapesIsCorrupt() {
        corruptRecord("1\tTO_READ\t%FF%FE\tx");
        corruptRecord("1\tTO_READ\tA\t%C3");
    }

    @Test
    void encodedLoneSurrogateIsCorrupt() {
        corruptRecord("1\tTO_READ\t%ED%A0%80\tx");
        corruptRecord("1\tTO_READ\tA\t%ED%B0%80");
    }

    // ---- rule 8: validator rules applied on load ----

    @Test
    void blankTitleIsCorrupt() {
        corruptRecord("1\tTO_READ\t\tx");
    }

    @Test
    void blankAuthorIsCorrupt() {
        corruptRecord("1\tTO_READ\tA\t");
    }

    @Test
    void whitespaceOnlyValuesAreCorrupt() {
        corruptRecord("1\tTO_READ\t+\tx");
        corruptRecord("1\tTO_READ\tA\t%09");
    }

    @Test
    void valuesOver200CodePointsAreCorrupt() {
        String over = "a".repeat(201);
        corruptRecord("1\tTO_READ\t" + over + "\tx");
        corruptRecord("1\tTO_READ\tA\t" + over);
    }

    @Test
    void controlCharacterEscapesAreCorrupt() {
        corruptRecord("1\tTO_READ\tA%00B\tx");
        corruptRecord("1\tTO_READ\tA\tB%0AC");
        corruptRecord("1\tTO_READ\tA%09B\tx");
    }

    @Test
    void whitespacePaddedStoredValuesAreCorrupt() {
        corruptRecord("1\tTO_READ\t%20Dune\tx"); // non-canonical form of padding
        corruptRecord("1\tTO_READ\t+Dune\tx"); // canonical form, still padded
        corruptRecord("1\tTO_READ\tDune+\tx");
        corruptRecord("1\tTO_READ\tA\t+Frank");
        corruptRecord("1\tTO_READ\tA\tFrank%0A"); // trailing control whitespace
    }

    // ---- rule 9: duplicates ----

    @Test
    void duplicateNormalizedTitleAndAuthorIsCorrupt() {
        corrupt(file("1\tTO_READ\tDune\tFrank", "2\tTO_READ\tdune\tFRANK"));
    }

    @Test
    void duplicateAfterStrippingAndCaseFoldingIsCorrupt() {
        // Case-only difference: the key is normalized, so this is a duplicate.
        corrupt(file("1\tTO_READ\tDune\tFrank", "2\tFINISHED\tDUNE\tfrank"));
    }

    @Test
    void sameTitleWithDifferentAuthorIsAllowed() throws StorageException {
        LoadResult r = BookFileCodec.decode(file("1\tTO_READ\tDune\tFrank", "2\tTO_READ\tDune\tBrian"));
        assertEquals(2, r.books().size());
        assertEquals(3L, r.nextId());
    }

    // ---- error shape ----

    @Test
    void everyDecodeFailureIsCorruptKind() {
        byte[][] bad = {
            new byte[0],
            bytes("junk\n"),
            bytes(H),
            bytes(H + "\r\n"),
            file("1\tTO_READ\tA"),
            file("x\tTO_READ\tA\tb"),
            file("1\tNOPE\tA\tb"),
            file("1\tTO_READ\t%zz\tb"),
            file("1\tTO_READ\t\tb"),
            file("1\tTO_READ\tA\tb", "2\tTO_READ\ta\tB")
        };
        for (byte[] b : bad) {
            assertEquals(StorageException.Kind.CORRUPT, assertThrows(StorageException.class, () -> BookFileCodec.decode(b)).kind());
        }
    }

    @Test
    void failureMessagesNameTheLineButNeverFieldContent() {
        StorageException e = corrupt(file("1\tTO_READ\tSecretTitle\tSecretAuthor", "2\tBOGUS\tSecretTitle2\tSecretAuthor2"));
        assertTrue(e.getMessage().contains("Line 3"), e.getMessage());
        assertFalse(e.getMessage().contains("Secret"));
        assertFalse(e.getMessage().contains("BOGUS"));
        assertEquals(null, e.getCause());
    }

    @Test
    void validationFailureMessageDoesNotEchoFieldContent() {
        StorageException e = corruptRecord("1\tTO_READ\tA%00SecretBook\tx");
        assertFalse(e.getMessage().contains("SecretBook"));
        assertTrue(e.getMessage().contains("Line 2"), e.getMessage());
    }

    // ---- StorageException / LoadResult / BookStore ----

    @Test
    void storageExceptionHasFourKindsAndReturnsTheOneGiven() {
        assertEquals(4, StorageException.Kind.values().length);
        for (StorageException.Kind k : StorageException.Kind.values()) {
            StorageException e = new StorageException(k, "m");
            assertSame(k, e.kind());
            assertEquals("m", e.getMessage());
        }
    }

    @Test
    void storageExceptionPreservesCause() {
        Throwable cause = new java.io.IOException("disk");
        StorageException e = new StorageException(StorageException.Kind.UNREADABLE, "m", cause);
        assertSame(cause, e.getCause());
        assertEquals(StorageException.Kind.UNREADABLE, e.kind());
    }

    @Test
    void loadResultCopiesItsBookList() {
        java.util.ArrayList<Book> src = new java.util.ArrayList<>();
        src.add(book(1, "A", "b", ReadingStatus.TO_READ));
        LoadResult r = new LoadResult(src, 2);
        src.clear();
        assertEquals(1, r.books().size());
        assertThrows(UnsupportedOperationException.class, () -> r.books().clear());
    }

    @Test
    void decodeDoesNotMutateItsInputArray() throws StorageException {
        byte[] data = file("1\tTO_READ\tCaf%C3%A9\tx", "2\tREADING\tB\ty");
        byte[] copy = data.clone();
        BookFileCodec.decode(data);
        assertArrayEquals(copy, data);
        byte[] bad = bytes(H + "\n1\tNOPE\tA\tb\n");
        byte[] badCopy = bad.clone();
        corrupt(bad);
        assertArrayEquals(badCopy, bad);
    }
}
