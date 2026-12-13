package com.readingshelf.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class AppErrorTest {

    @Test
    void fieldErrorsAreDefensivelyCopied() {
        List<FieldError> src = new ArrayList<>();
        src.add(new FieldError("title", "Title is required."));
        AppError e = new AppError(ErrorCode.VALIDATION_FAILED, "Please correct the highlighted fields.", src);
        src.add(new FieldError("author", "Author is required."));
        assertEquals(1, e.fieldErrors().size());
    }

    @Test
    void fieldErrorsListIsUnmodifiable() {
        AppError e = new AppError(ErrorCode.VALIDATION_FAILED, "m",
                List.of(new FieldError("title", "t")));
        assertThrows(UnsupportedOperationException.class,
                () -> e.fieldErrors().add(new FieldError("author", "a")));
    }

    @Test
    void nullFieldErrorsBecomesEmpty() {
        AppError e = new AppError(ErrorCode.INTERNAL_ERROR, "m", null);
        assertTrue(e.fieldErrors().isEmpty());
        assertTrue(AppError.of(ErrorCode.INTERNAL_ERROR, "m").fieldErrors().isEmpty());
    }

    @Test
    void nullCodeOrMessageRejected() {
        assertThrows(NullPointerException.class, () -> AppError.of(null, "m"));
        assertThrows(NullPointerException.class, () -> AppError.of(ErrorCode.INTERNAL_ERROR, null));
    }

    @Test
    void errorCodeEnumHasExactlyTheElevenArchitectureCodes() {
        Set<String> expected = Set.of("VALIDATION_FAILED", "DUPLICATE_BOOK", "BOOK_NOT_FOUND",
                "ROUTE_NOT_FOUND", "METHOD_NOT_ALLOWED", "FORBIDDEN_ORIGIN", "BAD_REQUEST",
                "PAYLOAD_TOO_LARGE", "UNSUPPORTED_MEDIA_TYPE", "STORAGE_WRITE_FAILED", "INTERNAL_ERROR");
        Set<String> actual = Arrays.stream(ErrorCode.values()).map(Enum::name).collect(Collectors.toSet());
        assertEquals(expected, actual);
        assertEquals(11, ErrorCode.values().length);
    }

    @Test
    void domainPackageHasNoHttpStatusKnowledge() {
        for (Class<?> c : new Class<?>[] {ErrorCode.class, AppError.class}) {
            for (Field f : c.getDeclaredFields()) {
                assertFalse(f.getName().toLowerCase().contains("status"), c + " field " + f.getName());
            }
            for (Method m : c.getDeclaredMethods()) {
                assertFalse(m.getName().toLowerCase().contains("status"), c + " method " + m.getName());
                assertFalse(m.getName().toLowerCase().contains("http"), c + " method " + m.getName());
            }
        }
    }

    @Test
    void bookIsImmutableValueRecord() {
        Book a = new Book(1L, "T", "A", ReadingStatus.READING);
        Book b = new Book(1L, "T", "A", ReadingStatus.READING);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertTrue(Arrays.stream(Book.class.getDeclaredFields())
                .allMatch(f -> java.lang.reflect.Modifier.isFinal(f.getModifiers())));
    }

    @Test
    void bookRejectsNullFields() {
        assertThrows(NullPointerException.class, () -> new Book(1L, null, "A", ReadingStatus.READING));
        assertThrows(NullPointerException.class, () -> new Book(1L, "T", null, ReadingStatus.READING));
        assertThrows(NullPointerException.class, () -> new Book(1L, "T", "A", null));
    }

    @Test
    void fieldErrorRejectsNullFields() {
        assertThrows(NullPointerException.class, () -> new FieldError(null, "m"));
        assertThrows(NullPointerException.class, () -> new FieldError("title", null));
    }
}
