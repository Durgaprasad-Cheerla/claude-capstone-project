package com.readingshelf.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ResultTest {

    private static final AppError ERR = AppError.of(ErrorCode.BOOK_NOT_FOUND, "That book was not found.");

    @Test
    void successCarriesValueAndIsSuccess() {
        Result<String> r = Result.success("ok");
        assertTrue(r.isSuccess());
        assertEquals("ok", r.value());
    }

    @Test
    void failureCarriesErrorAndIsNotSuccess() {
        Result<String> r = Result.failure(ERR);
        assertFalse(r.isSuccess());
        assertEquals(ERR, r.error());
    }

    @Test
    void valueOnFailureThrowsIllegalState() {
        Result<String> r = Result.failure(ERR);
        assertThrows(IllegalStateException.class, r::value);
    }

    @Test
    void errorOnSuccessThrowsIllegalState() {
        Result<String> r = Result.success("ok");
        assertThrows(IllegalStateException.class, r::error);
    }

    @Test
    void failureRejectsNullError() {
        assertThrows(NullPointerException.class, () -> Result.failure(null));
    }

    @Test
    void resultIsSealedToSuccessAndFailure() {
        Class<?>[] permitted = Result.class.getPermittedSubclasses();
        assertTrue(Result.class.isSealed());
        assertEquals(2, permitted.length);
        assertTrue(Result.success(5) instanceof Result.Success<Integer>);
        assertTrue(Result.<Integer>failure(ERR) instanceof Result.Failure<Integer>);
    }
}
