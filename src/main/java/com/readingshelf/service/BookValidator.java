package com.readingshelf.service;

import com.readingshelf.domain.FieldError;
import com.readingshelf.domain.ReadingStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Pure, total validation and normalization of book form input. Never throws, even on null. */
public final class BookValidator {

    public static final int MAX_LENGTH = 200;
    public static final String STATUS_MESSAGE = "Status must be one of: To Read, Reading, Finished.";

    private static final String TITLE = "title";
    private static final String AUTHOR = "author";
    private static final String STATUS = "status";

    private BookValidator() {}

    public static ValidationResult validate(String title, String author, String status) {
        String t = normalize(title);
        String a = normalize(author);
        List<FieldError> errors = new ArrayList<>();

        checkText(TITLE, "Title", t, errors);
        checkText(AUTHOR, "Author", a, errors);

        ReadingStatus parsed;
        if (status == null || status.isEmpty()) {
            parsed = ReadingStatus.TO_READ;
        } else {
            Optional<ReadingStatus> p = ReadingStatus.parse(status);
            parsed = p.orElse(null);
            if (p.isEmpty()) {
                errors.add(new FieldError(STATUS, STATUS_MESSAGE));
            }
        }
        return new ValidationResult(t, a, parsed, errors);
    }

    /** Normalized duplicate key: strip + lower-case (Locale.ROOT) of each field, NUL-joined. */
    public static String duplicateKey(String title, String author) {
        return key(title) + "\u0000" + key(author);
    }

    private static String key(String s) {
        return normalize(s).toLowerCase(Locale.ROOT);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.strip();
    }

    private static void checkText(String field, String label, String value, List<FieldError> errors) {
        if (value.isEmpty()) {
            errors.add(new FieldError(field, label + " is required."));
        } else if (hasForbiddenCharacter(value)) {
            errors.add(new FieldError(field, label + " contains characters that are not allowed."));
        } else if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            errors.add(
                    new FieldError(
                            field, label + " must be at most " + MAX_LENGTH + " characters."));
        }
    }

    private static boolean hasForbiddenCharacter(String s) {
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1))) {
                    return true;
                }
                i += 2;
                continue;
            }
            if (Character.isLowSurrogate(c) || Character.isISOControl(c)) {
                return true;
            }
            i++;
        }
        return false;
    }
}
