package com.readingshelf.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BookValidatorTest {

    private static final String TITLE_REQUIRED = "Title is required.";
    private static final String AUTHOR_REQUIRED = "Author is required.";
    private static final String TITLE_LONG = "Title must be at most 200 characters.";
    private static final String AUTHOR_LONG = "Author must be at most 200 characters.";
    private static final String TITLE_CHARS = "Title contains characters that are not allowed.";
    private static final String AUTHOR_CHARS = "Author contains characters that are not allowed.";
    private static final String STATUS_BAD = "Status must be one of: To Read, Reading, Finished.";

    private static final String EMOJI = "😀";

    private static ValidationResult ok(String title, String author, String status) {
        return BookValidator.validate(title, author, status);
    }

    // ---- FR-02 required fields ----

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", " ", "   "})
    void blankTitleIsRequired(String blank) {
        ValidationResult r = ok(blank, "Frank Herbert", "READING");
        assertEquals(List.of(new FieldError("title", TITLE_REQUIRED)), r.errors());
        assertEquals("", r.title());
        assertFalse(r.isValid());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", " ", "   "})
    void blankAuthorIsRequired(String blank) {
        ValidationResult r = ok("Dune", blank, "READING");
        assertEquals(List.of(new FieldError("author", AUTHOR_REQUIRED)), r.errors());
        assertEquals("", r.author());
    }

    @Test
    void nullTitleAndAuthorAreRequired() {
        assertEquals(List.of(new FieldError("title", TITLE_REQUIRED)), ok(null, "A", null).errors());
        assertEquals(List.of(new FieldError("author", AUTHOR_REQUIRED)), ok("T", null, null).errors());
    }

    @Test
    void bothBlankGivesExactlyTwoErrorsInOrder() {
        ValidationResult r = ok("  ", "", "");
        assertEquals(
                List.of(
                        new FieldError("title", TITLE_REQUIRED),
                        new FieldError("author", AUTHOR_REQUIRED)),
                r.errors());
    }

    @Test
    void validInputReturnsStrippedValues() {
        ValidationResult r = ok("  Dune ", " Frank Herbert  ", "FINISHED");
        assertTrue(r.isValid());
        assertEquals("Dune", r.title());
        assertEquals("Frank Herbert", r.author());
        assertEquals(ReadingStatus.FINISHED, r.status());
    }

    // ---- FR-03 length ----

    @Test
    void exactly200CharactersIsValid() {
        assertTrue(ok("a".repeat(200), "b".repeat(200), null).isValid());
    }

    @Test
    void title201IsRejected() {
        ValidationResult r = ok("a".repeat(201), "B", null);
        assertEquals(List.of(new FieldError("title", TITLE_LONG)), r.errors());
    }

    @Test
    void author201IsRejected() {
        ValidationResult r = ok("T", "b".repeat(201), null);
        assertEquals(List.of(new FieldError("author", AUTHOR_LONG)), r.errors());
    }

    @Test
    void emojiCountAsCodePoints200Valid() {
        assertTrue(ok(EMOJI.repeat(200), EMOJI.repeat(200), null).isValid());
    }

    @Test
    void emojiCountAsCodePoints201Rejected() {
        ValidationResult r = ok(EMOJI.repeat(201), EMOJI.repeat(201), null);
        assertEquals(
                List.of(new FieldError("title", TITLE_LONG), new FieldError("author", AUTHOR_LONG)),
                r.errors());
    }

    @Test
    void lengthIsMeasuredAfterStripping() {
        String padded = "  " + "a".repeat(200) + "  ";
        ValidationResult r = ok(padded, padded, null);
        assertTrue(r.isValid());
        assertEquals(200, r.title().length());
    }

    // ---- NFR-03 / F-03 control characters and surrogates ----

    @ParameterizedTest
    @ValueSource(strings = {"a\tb", "a\nb", "a\rb", "a\u0000b", "a\u007Fb"})
    void controlCharactersInTheMiddleAreRejectedForTitle(String bad) {
        ValidationResult r = ok(bad, "Author", null);
        assertEquals(List.of(new FieldError("title", TITLE_CHARS)), r.errors());
    }

    @ParameterizedTest
    @ValueSource(strings = {"a\tb", "a\nb", "a\rb", "a\u0000b", "a\u007Fb"})
    void controlCharactersInTheMiddleAreRejectedForAuthor(String bad) {
        ValidationResult r = ok("Title", bad, null);
        assertEquals(List.of(new FieldError("author", AUTHOR_CHARS)), r.errors());
    }

    @Test
    void loneHighSurrogateIsRejected() {
        assertEquals(
                List.of(new FieldError("title", TITLE_CHARS)),
                ok("a\uD83Db", "A", null).errors());
        assertEquals(
                List.of(new FieldError("author", AUTHOR_CHARS)),
                ok("T", "a\uD83D", null).errors());
    }

    @Test
    void loneLowSurrogateIsRejected() {
        assertEquals(
                List.of(new FieldError("title", TITLE_CHARS)),
                ok("a\uDE00b", "A", null).errors());
        assertEquals(
                List.of(new FieldError("author", AUTHOR_CHARS)),
                ok("T", "\uDE00", null).errors());
    }

    @Test
    void reversedSurrogatePairIsRejected() {
        assertEquals(
                List.of(new FieldError("title", TITLE_CHARS)),
                ok("\uDE00\uD83D", "A", null).errors());
    }

    @Test
    void wellFormedEmojiIsAccepted() {
        ValidationResult r = ok("Read " + EMOJI, EMOJI + " Author", null);
        assertTrue(r.isValid());
        assertEquals("Read " + EMOJI, r.title());
    }

    @Test
    void leadingAndTrailingTabOrNewlineIsStrippedAndAccepted() {
        ValidationResult r = ok("\tDune\n", "\r\nFrank Herbert\t", null);
        assertTrue(r.isValid());
        assertEquals("Dune", r.title());
        assertEquals("Frank Herbert", r.author());
    }

    @Test
    void controlCharacterWithOverLengthReportsOnlyNotAllowed() {
        String bad = "a".repeat(250) + "\u0000";
        ValidationResult r = ok(bad, "A", null);
        assertEquals(List.of(new FieldError("title", TITLE_CHARS)), r.errors());
    }

    // ---- FR-04 status ----

    @Test
    void nullAndEmptyStatusDefaultToToRead() {
        for (String s : new String[] {null, ""}) {
            ValidationResult r = ok("T", "A", s);
            assertTrue(r.isValid());
            assertEquals(ReadingStatus.TO_READ, r.status());
        }
    }

    @Test
    void threeValidTokensAreAccepted() {
        assertEquals(ReadingStatus.TO_READ, ok("T", "A", "TO_READ").status());
        assertEquals(ReadingStatus.READING, ok("T", "A", "READING").status());
        assertEquals(ReadingStatus.FINISHED, ok("T", "A", "FINISHED").status());
    }

    @ParameterizedTest
    @ValueSource(strings = {"reading", "Reading", " READING", "To Read", "BOGUS"})
    void invalidStatusTokensAreRejectedWithExactMessage(String bad) {
        ValidationResult r = ok("T", "A", bad);
        assertEquals(List.of(new FieldError("status", STATUS_BAD)), r.errors());
        assertNull(r.status());
        assertEquals(STATUS_BAD, BookValidator.STATUS_MESSAGE);
    }

    @Test
    void blankTitleWithBadStatusReturnsBoth() {
        ValidationResult r = ok("", "A", "BOGUS");
        assertEquals(
                List.of(new FieldError("title", TITLE_REQUIRED), new FieldError("status", STATUS_BAD)),
                r.errors());
    }

    @Test
    void allThreeBadReturnsThreeErrorsInOrder() {
        ValidationResult r = ok("", "", "nope");
        assertEquals(
                List.of(
                        new FieldError("title", TITLE_REQUIRED),
                        new FieldError("author", AUTHOR_REQUIRED),
                        new FieldError("status", STATUS_BAD)),
                r.errors());
    }

    // ---- FR-05 duplicate key ----

    @Test
    void duplicateKeyIgnoresCaseAndSurroundingWhitespace() {
        assertEquals(
                BookValidator.duplicateKey("Dune", "Frank Herbert"),
                BookValidator.duplicateKey("  dune ", "FRANK herbert"));
    }

    @Test
    void duplicateKeyDiffersForDifferentAuthorOrTitle() {
        String base = BookValidator.duplicateKey("Dune", "Frank Herbert");
        assertNotEquals(base, BookValidator.duplicateKey("Dune", "Brian Herbert"));
        assertNotEquals(base, BookValidator.duplicateKey("Dune Messiah", "Frank Herbert"));
    }

    @Test
    void duplicateKeyUsesRootLocaleNotDefaultLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"));
            assertEquals("i\u0000i", BookValidator.duplicateKey("I", "I"));
            assertEquals(BookValidator.duplicateKey("TITLE", "I"), BookValidator.duplicateKey("title", "i"));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void duplicateKeySeparatorPreventsFieldBoundaryCollision() {
        assertNotEquals(BookValidator.duplicateKey("ab", "c"), BookValidator.duplicateKey("a", "bc"));
    }

    // ---- totality and immutability ----

    @Test
    void validateAllNullDoesNotThrowAndReturnsTwoRequiredErrors() {
        ValidationResult r = ok(null, null, null);
        assertEquals(
                List.of(
                        new FieldError("title", TITLE_REQUIRED),
                        new FieldError("author", AUTHOR_REQUIRED)),
                r.errors());
        assertEquals(ReadingStatus.TO_READ, r.status());
    }

    @Test
    void duplicateKeyAcceptsNull() {
        assertEquals("\u0000", BookValidator.duplicateKey(null, null));
    }

    @Test
    void errorsListIsUnmodifiable() {
        ValidationResult r = ok("", "", null);
        assertThrows(
                UnsupportedOperationException.class,
                () -> r.errors().add(new FieldError("x", "y")));
    }
}
