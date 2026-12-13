package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.domain.Result;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads and parses an {@code application/x-www-form-urlencoded} request body.
 *
 * <p>The read is bounded by actual bytes received (never by headers): it never requests more than
 * cap + 1 bytes in total and stops as soon as that many have arrived. Decoding is strict UTF-8
 * (malformed input is reported, never replaced). Percent escapes must be exactly '%' plus two ASCII
 * hex digits. Duplicate keys: the first value wins. Pairs with an empty key and stray '&amp;' are
 * skipped. Failures are returned as {@link HttpErrorMapping#error} values; nothing is thrown for
 * expected failures. The supplied stream is never closed by this class.
 */
public final class FormBodyReader {

    private static final int CHUNK = 4096;

    private FormBodyReader() {}

    /** Reads at most {@link RequestGuard#MAX_BODY_BYTES} bytes and parses them. */
    public static Result<Map<String, String>> read(InputStream body) {
        return read(body, RequestGuard.MAX_BODY_BYTES);
    }

    static Result<Map<String, String>> read(InputStream body, int maxBytes) {
        if (body == null) {
            return fail(ErrorCode.BAD_REQUEST);
        }
        long limit = (long) maxBytes + 1;
        ByteArrayOutputStream collected = new ByteArrayOutputStream();
        byte[] buffer = new byte[CHUNK];
        long total = 0;
        try {
            while (total < limit) {
                int want = (int) Math.min(buffer.length, limit - total);
                int n = body.read(buffer, 0, want);
                if (n < 0) {
                    break;
                }
                if (n == 0) {
                    continue;
                }
                collected.write(buffer, 0, n);
                total += n;
            }
        } catch (IOException e) {
            return fail(ErrorCode.BAD_REQUEST);
        }
        if (total > maxBytes) {
            return fail(ErrorCode.PAYLOAD_TOO_LARGE);
        }
        return parse(collected.toByteArray());
    }

    /** Strict UTF-8 decode, then form parse. */
    static Result<Map<String, String>> parse(byte[] body) {
        String text;
        try {
            text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(body))
                    .toString();
        } catch (CharacterCodingException e) {
            return fail(ErrorCode.BAD_REQUEST);
        }

        Map<String, String> fields = new LinkedHashMap<>();
        int start = 0;
        int length = text.length();
        while (start <= length) {
            int amp = text.indexOf('&', start);
            int end = amp < 0 ? length : amp;
            if (end > start) {
                String pair = text.substring(start, end);
                int eq = pair.indexOf('=');
                String rawKey = eq < 0 ? pair : pair.substring(0, eq);
                String rawValue = eq < 0 ? "" : pair.substring(eq + 1);
                if (!rawKey.isEmpty()) {
                    String key = decodeComponent(rawKey);
                    String value = key == null ? null : decodeComponent(rawValue);
                    if (key == null || value == null) {
                        return fail(ErrorCode.BAD_REQUEST);
                    }
                    if (!key.isEmpty()) {
                        fields.putIfAbsent(key, value);
                    }
                }
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return Result.success(Collections.unmodifiableMap(fields));
    }

    /** Returns the decoded component, or null when an escape or its UTF-8 bytes are invalid. */
    private static String decodeComponent(String raw) {
        if (raw.indexOf('%') < 0 && raw.indexOf('+') < 0) {
            return raw;
        }
        StringBuilder out = new StringBuilder(raw.length());
        ByteArrayOutputStream pending = new ByteArrayOutputStream();
        int i = 0;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '%') {
                if (i + 2 >= raw.length()) {
                    return null;
                }
                int hi = hex(raw.charAt(i + 1));
                int lo = hex(raw.charAt(i + 2));
                if (hi < 0 || lo < 0) {
                    return null;
                }
                pending.write((hi << 4) | lo);
                i += 3;
                continue;
            }
            if (!flush(pending, out)) {
                return null;
            }
            out.append(c == '+' ? ' ' : c);
            i++;
        }
        return flush(pending, out) ? out.toString() : null;
    }

    private static boolean flush(ByteArrayOutputStream pending, StringBuilder out) {
        if (pending.size() == 0) {
            return true;
        }
        try {
            out.append(StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(pending.toByteArray())));
        } catch (CharacterCodingException e) {
            return false;
        }
        pending.reset();
        return true;
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    private static Result<Map<String, String>> fail(ErrorCode code) {
        AppError error = HttpErrorMapping.error(code);
        return Result.failure(error);
    }
}
