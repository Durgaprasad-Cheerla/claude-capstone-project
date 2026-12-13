package com.readingshelf.storage;

import com.readingshelf.domain.Book;
import com.readingshelf.domain.ReadingStatus;
import com.readingshelf.service.BookValidator;
import com.readingshelf.service.ValidationResult;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure codec for storage format v1: a header line, then one line per book
 * {@code id TAB STATUS TAB urlencoded-title TAB urlencoded-author}, UTF-8, LF line endings, every
 * line (including the last) LF-terminated. Decoding is strict: any deviation is CORRUPT. Messages
 * name the line number and the rule violated, never field content.
 */
public final class BookFileCodec {

    public static final String HEADER = "READING-SHELF-DATA v1";

    private BookFileCodec() {}

    /** Encodes books in the given order. Does not re-validate. */
    public static byte[] encode(List<Book> books) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        for (Book b : books) {
            sb.append(b.id())
                    .append('\t')
                    .append(b.status().name())
                    .append('\t')
                    .append(URLEncoder.encode(b.title(), StandardCharsets.UTF_8))
                    .append('\t')
                    .append(URLEncoder.encode(b.author(), StandardCharsets.UTF_8))
                    .append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Strictly decodes bytes; every failure is {@link StorageException.Kind#CORRUPT}. */
    public static LoadResult decode(byte[] data) throws StorageException {
        if (data.length == 0) {
            throw corrupt("File is empty (0 bytes).");
        }
        String text;
        try {
            text =
                    StandardCharsets.UTF_8
                            .newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(data))
                            .toString();
        } catch (CharacterCodingException e) {
            throw corrupt("File is not valid UTF-8.");
        }
        if (text.indexOf('\r') >= 0) {
            throw corrupt("File contains a carriage return; only LF line endings are allowed.");
        }
        if (text.charAt(text.length() - 1) != '\n') {
            throw corrupt("File does not end with a line feed.");
        }
        String[] lines = text.substring(0, text.length() - 1).split("\n", -1);
        if (!HEADER.equals(lines[0])) {
            throw corrupt("Line 1: header is missing or not the expected format header.");
        }

        List<Book> books = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();
        long maxId = 0;
        for (int i = 1; i < lines.length; i++) {
            int n = i + 1;
            String[] f = lines[i].split("\t", -1);
            if (f.length != 4) {
                throw corrupt("Line " + n + ": record must have exactly 4 tab-separated fields.");
            }
            long id = parseId(f[0], n);
            if (!ids.add(id)) {
                throw corrupt("Line " + n + ": duplicate id.");
            }
            ReadingStatus status;
            try {
                status = ReadingStatus.valueOf(f[1]);
            } catch (IllegalArgumentException e) {
                throw corrupt("Line " + n + ": status is not a known status name.");
            }
            String title = decodeField(f[2], "title", n);
            String author = decodeField(f[3], "author", n);
            ValidationResult v = BookValidator.validate(title, author, status.name());
            if (!v.isValid()) {
                throw corrupt("Line " + n + ": title or author violates the validation rules.");
            }
            if (!v.title().equals(title) || !v.author().equals(author)) {
                throw corrupt(
                        "Line " + n + ": title or author has leading or trailing whitespace.");
            }
            if (!keys.add(BookValidator.duplicateKey(title, author))) {
                throw corrupt("Line " + n + ": duplicate title and author.");
            }
            books.add(new Book(id, title, author, status));
            maxId = Math.max(maxId, id);
        }
        if (books.isEmpty()) {
            return new LoadResult(List.of(), 1);
        }
        if (maxId == Long.MAX_VALUE) {
            throw corrupt("Highest id leaves no room to allocate a next id.");
        }
        return new LoadResult(books, maxId + 1);
    }

    private static long parseId(String s, int line) throws StorageException {
        if (s.isEmpty()) {
            throw corrupt("Line " + line + ": id is not a positive number.");
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                throw corrupt("Line " + line + ": id is not a positive number.");
            }
        }
        long id;
        try {
            id = Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw corrupt("Line " + line + ": id is out of range.");
        }
        if (id <= 0) {
            throw corrupt("Line " + line + ": id is not a positive number.");
        }
        return id;
    }

    private static String decodeField(String stored, String name, int line)
            throws StorageException {
        String decoded;
        try {
            decoded = URLDecoder.decode(stored, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw corrupt("Line " + line + ": " + name + " is not validly encoded.");
        }
        if (!URLEncoder.encode(decoded, StandardCharsets.UTF_8).equals(stored)) {
            throw corrupt("Line " + line + ": " + name + " is not in canonical encoded form.");
        }
        return decoded;
    }

    private static StorageException corrupt(String message) {
        return new StorageException(StorageException.Kind.CORRUPT, message);
    }
}
