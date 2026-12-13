package com.readingshelf.domain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReadingStatusTest {

    @Test
    void parseAcceptsExactlyTheThreeTokens() {
        assertEquals(Optional.of(ReadingStatus.TO_READ), ReadingStatus.parse("TO_READ"));
        assertEquals(Optional.of(ReadingStatus.READING), ReadingStatus.parse("READING"));
        assertEquals(Optional.of(ReadingStatus.FINISHED), ReadingStatus.parse("FINISHED"));
    }

    @Test
    void parseRejectsLowercaseAndMixedCase() {
        assertTrue(ReadingStatus.parse("reading").isEmpty());
        assertTrue(ReadingStatus.parse("Finished").isEmpty());
        assertTrue(ReadingStatus.parse("To_Read").isEmpty());
    }

    @Test
    void parseRejectsLeadingAndTrailingWhitespace() {
        assertTrue(ReadingStatus.parse(" READING").isEmpty());
        assertTrue(ReadingStatus.parse("READING ").isEmpty());
    }

    @Test
    void parseRejectsNullEmptyAndUnknown() {
        assertTrue(ReadingStatus.parse(null).isEmpty());
        assertTrue(ReadingStatus.parse("").isEmpty());
        assertTrue(ReadingStatus.parse("To Read").isEmpty());
        assertTrue(ReadingStatus.parse("DONE").isEmpty());
    }

    @Test
    void labelsAreToReadReadingFinished() {
        assertEquals("To Read", ReadingStatus.TO_READ.label());
        assertEquals("Reading", ReadingStatus.READING.label());
        assertEquals("Finished", ReadingStatus.FINISHED.label());
    }

    @Test
    void valuesAreExactlyThreeInOrder() {
        assertArrayEquals(
                new ReadingStatus[] {ReadingStatus.TO_READ, ReadingStatus.READING, ReadingStatus.FINISHED},
                ReadingStatus.values());
    }
}
