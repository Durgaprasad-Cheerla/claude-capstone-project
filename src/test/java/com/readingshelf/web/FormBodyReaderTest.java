package com.readingshelf.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.readingshelf.domain.ErrorCode;
import com.readingshelf.domain.Result;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Traces: NFR-02, NFR-03, FR-10, F-02, F-03. */
class FormBodyReaderTest {

    private static final int CAP = RequestGuard.MAX_BODY_BYTES;

    private static InputStream stream(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, String> ok(String body) {
        Result<Map<String, String>> r = FormBodyReader.read(stream(body));
        assertTrue(r.isSuccess(), () -> "expected success for: " + body);
        return r.value();
    }

    private static void assertFailure(Result<Map<String, String>> r, ErrorCode code) {
        assertFalse(r.isSuccess());
        assertEquals(code, r.error().code());
        assertEquals(HttpErrorMapping.error(code).message(), r.error().message());
    }

    private static void assertBadRequest(String body) {
        assertFailure(FormBodyReader.read(stream(body)), ErrorCode.BAD_REQUEST);
    }

    private static byte[] bodyOfSize(int size) {
        byte[] b = new byte[size];
        Arrays.fill(b, (byte) 'x');
        b[0] = 'a';
        b[1] = '=';
        return b;
    }

    /** Hands out at most {@code chunk} bytes per read call. */
    private static class ChunkedStream extends InputStream {
        private final byte[] data;
        private final int chunk;
        private int pos;

        ChunkedStream(byte[] data, int chunk) {
            this.data = data;
            this.chunk = chunk;
        }

        @Override
        public int read() {
            return pos < data.length ? data[pos++] & 0xFF : -1;
        }

        @Override
        public int read(byte[] b, int off, int len) {
            if (pos >= data.length) {
                return -1;
            }
            int n = Math.min(Math.min(len, chunk), data.length - pos);
            System.arraycopy(data, pos, b, off, n);
            pos += n;
            return n;
        }
    }

    /** Endless stream that counts the bytes it hands out. */
    private static class EndlessStream extends InputStream {
        final AtomicInteger handedOut = new AtomicInteger();

        @Override
        public int read() {
            handedOut.incrementAndGet();
            return 'x';
        }

        @Override
        public int read(byte[] b, int off, int len) {
            Arrays.fill(b, off, off + len, (byte) 'x');
            handedOut.addAndGet(len);
            return len;
        }
    }

    // ---- parsing ----

    @Test
    void parsesMultiFieldBody() {
        Map<String, String> m = ok("title=Dune&author=Frank+Herbert&status=READING");
        assertEquals(Map.of("title", "Dune", "author", "Frank Herbert", "status", "READING"), m);
    }

    @Test
    void plusBecomesSpaceInKeysAndValues() {
        assertEquals(Map.of("a b", "c d"), ok("a+b=c+d"));
    }

    @Test
    void escapedPlusStaysLiteralPlus() {
        assertEquals("a+b", ok("k=a%2Bb").get("k"));
    }

    @Test
    void decodesUtf8Escapes() {
        assertEquals("é", ok("k=%C3%A9").get("k"));
    }

    @Test
    void escapedAmpersandAndEqualsStayInsideValues() {
        Map<String, String> m = ok("a=x%26y%3Dz&b=2");
        assertEquals("x&y=z", m.get("a"));
        assertEquals("2", m.get("b"));
        assertEquals(2, m.size());
    }

    @Test
    void mixesLiteralAndEscapedNonAscii() {
        assertEquals("éé€", ok("k=é%C3%A9%E2%82%AC").get("k"));
        assertEquals("v", ok("%C3%A9é=v").get("éé"));
    }

    @Test
    void emptyBodyGivesEmptyMap() {
        assertTrue(ok("").isEmpty());
    }

    @Test
    void emptyStreamGivesEmptyMap() {
        Result<Map<String, String>> r = FormBodyReader.read(new ByteArrayInputStream(new byte[0]));
        assertTrue(r.isSuccess());
        assertTrue(r.value().isEmpty());
    }

    @Test
    void strayAmpersandsAreSkipped() {
        assertEquals(Map.of("a", "1", "b", "2"), ok("&&a=1&&b=2&&"));
        assertTrue(ok("&").isEmpty());
        assertTrue(ok("&&&").isEmpty());
    }

    @Test
    void flagWithoutEqualsAndEmptyValueGiveEmptyString() {
        Map<String, String> m = ok("flag&a=&b=1");
        assertEquals("", m.get("flag"));
        assertEquals("", m.get("a"));
        assertEquals("1", m.get("b"));
    }

    @Test
    void emptyKeyPairIsSkipped() {
        assertEquals(Map.of("b", "2"), ok("=x&b=2"));
        assertTrue(ok("=").isEmpty());
    }

    @Test
    void splitsOnFirstEqualsOnly() {
        assertEquals("b=c", ok("a=b=c").get("a"));
    }

    @Test
    void duplicateKeysFirstValueWins() {
        Map<String, String> m = ok("a=1&a=2&a=3");
        assertEquals("1", m.get("a"));
        assertEquals(1, m.size());
    }

    @Test
    void unknownKeysAreKept() {
        assertEquals("1", ok("zzz=1").get("zzz"));
    }

    @Test
    void keysAreCaseSensitive() {
        Map<String, String> m = ok("Title=A&title=B");
        assertEquals("A", m.get("Title"));
        assertEquals("B", m.get("title"));
    }

    @Test
    void resultIsUnmodifiable() {
        Map<String, String> m = ok("a=1");
        assertThrows(UnsupportedOperationException.class, () -> m.put("b", "2"));
        assertThrows(UnsupportedOperationException.class, () -> m.remove("a"));
    }

    @Test
    void resultKeepsInsertionOrder() {
        assertEquals(List.of("z", "a", "m"), new ArrayList<>(ok("z=1&a=2&m=3").keySet()));
    }

    @Test
    void bomIsNotStripped() {
        Map<String, String> m = ok("﻿a=1");
        assertEquals("1", m.get("﻿a"));
        assertFalse(m.containsKey("a"));
    }

    @Test
    void controlCharactersPassThrough() {
        assertEquals("\u0000", ok("a=%00").get("a"));
        assertEquals("a\u0001b", ok("k=a%01b").get("k"));
    }

    @Test
    void bareDecodedEscapeCanBeKey() {
        assertEquals("v", ok("%41=v").get("A"));
    }

    // ---- strict UTF-8 on raw bytes ----

    static List<byte[]> invalidUtf8() {
        return List.of(
                new byte[] {'a', '=', (byte) 0xC3, '(' },
                new byte[] {'a', '=', (byte) 0x80},
                new byte[] {'a', '=', (byte) 0xE2, (byte) 0x82},
                new byte[] {'a', '=', (byte) 0xC0, (byte) 0xAF},
                new byte[] {'a', '=', (byte) 0xED, (byte) 0xA0, (byte) 0x80});
    }

    @Test
    void invalidRawUtf8IsBadRequestNeverReplaced() {
        for (byte[] bad : invalidUtf8()) {
            Result<Map<String, String>> r = FormBodyReader.read(new ByteArrayInputStream(bad));
            assertFailure(r, ErrorCode.BAD_REQUEST);
            Result<Map<String, String>> p = FormBodyReader.parse(bad);
            assertFailure(p, ErrorCode.BAD_REQUEST);
        }
    }

    @Test
    void validFourByteEmojiIsAccepted() {
        String emoji = new String(Character.toChars(0x1F4DA));
        assertEquals(emoji, ok("t=" + emoji).get("t"));
    }

    // ---- strict percent escapes ----

    @ParameterizedTest
    @ValueSource(strings = {"%ZZ", "%4", "%", "%4G", "%%41", "%+1", "%G4", "%4%41", "a%"})
    void malformedEscapeInValueIsBadRequest(String bad) {
        assertBadRequest("k=" + bad);
        assertBadRequest("first=1&k=" + bad + "&z=2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"%ZZ", "%4", "%", "%4G", "%%41", "%+1", "%G4", "%4%41", "a%"})
    void malformedEscapeInKeyIsBadRequest(String bad) {
        assertBadRequest(bad + "=v");
        assertBadRequest(bad);
    }

    @ParameterizedTest
    @ValueSource(strings = {"%C3", "%FF", "%C0%80", "%ED%A0%80", "%E2%82", "%C3%28", "%80"})
    void escapedInvalidUtf8IsBadRequest(String bad) {
        assertBadRequest("k=" + bad);
        assertBadRequest(bad + "=v");
    }

    @ParameterizedTest
    @ValueSource(strings = {"%41", "%4a", "%4A", "%4a%4A"})
    void wellFormedEscapesAreAccepted(String good) {
        assertTrue(FormBodyReader.read(stream("k=" + good)).isSuccess());
    }

    @Test
    void hexCaseIsEquivalent() {
        assertEquals("J", ok("k=%4a").get("k"));
        assertEquals("J", ok("k=%4A").get("k"));
        assertEquals("A", ok("k=%41").get("k"));
    }

    @Test
    void malformedEscapeInDuplicateKeyStillFails() {
        assertBadRequest("a=1&a=%ZZ");
    }

    @Test
    void nonAsciiDigitsAreNotHex() {
        assertBadRequest("k=%١١");
        assertBadRequest("k=%４１");
    }

    // ---- bound boundaries ----

    @Test
    void exactlyCapBytesAccepted() {
        Result<Map<String, String>> r = FormBodyReader.read(new ByteArrayInputStream(bodyOfSize(CAP)));
        assertTrue(r.isSuccess());
        assertEquals(CAP - 2, r.value().get("a").length());
    }

    @Test
    void capPlusOneBytesRejectedAs413() {
        Result<Map<String, String>> r = FormBodyReader.read(new ByteArrayInputStream(bodyOfSize(CAP + 1)));
        assertFailure(r, ErrorCode.PAYLOAD_TOO_LARGE);
        assertEquals(413, HttpErrorMapping.status(r.error().code()));
    }

    @Test
    void capIsSixteenKiB() {
        assertEquals(16384, CAP);
    }

    // ---- lying / chunked ----

    @Test
    void oneMiBStreamIsRejectedRegardlessOfDeclaredLength() {
        int declared = 10;
        assertTrue(declared < CAP);
        Result<Map<String, String>> r =
                FormBodyReader.read(new ByteArrayInputStream(bodyOfSize(1024 * 1024)));
        assertFailure(r, ErrorCode.PAYLOAD_TOO_LARGE);
    }

    @Test
    void oneBytePerReadOverCapIsRejected() {
        assertFailure(FormBodyReader.read(new ChunkedStream(bodyOfSize(CAP + 1), 1)), ErrorCode.PAYLOAD_TOO_LARGE);
    }

    @Test
    void oneBytePerReadAtCapIsAccepted() {
        assertTrue(FormBodyReader.read(new ChunkedStream(bodyOfSize(CAP), 1)).isSuccess());
    }

    @Test
    void randomChunkingGivesSameResultAsWholeBody() {
        Random rnd = new Random(42);
        byte[] body = "title=Dune&author=Frank+Herbert&note=%C3%A9%E2%82%AC".getBytes(StandardCharsets.UTF_8);
        Map<String, String> expected = FormBodyReader.parse(body).value();
        for (int i = 0; i < 20; i++) {
            Result<Map<String, String>> r =
                    FormBodyReader.read(new ChunkedStream(body, 1 + rnd.nextInt(7)));
            assertEquals(expected, r.value());
        }
    }

    @Test
    void multiByteCharacterSplitAcrossReadsIsDecodedCorrectly() {
        byte[] body = "k=€é".getBytes(StandardCharsets.UTF_8);
        assertEquals("€é", FormBodyReader.read(new ChunkedStream(body, 1)).value().get("k"));
    }

    @Test
    void zeroByteReadIsRetriedNotTreatedAsEof() {
        byte[] body = "a=1&b=2".getBytes(StandardCharsets.UTF_8);
        InputStream in = new InputStream() {
            private int calls;
            private int pos;

            @Override
            public int read() {
                return pos < body.length ? body[pos++] : -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (calls++ < 3) {
                    return 0;
                }
                if (pos >= body.length) {
                    return -1;
                }
                int n = Math.min(len, body.length - pos);
                System.arraycopy(body, pos, b, off, n);
                pos += n;
                return n;
            }
        };
        assertEquals(Map.of("a", "1", "b", "2"), FormBodyReader.read(in).value());
    }

    // ---- never past cap + 1 ----

    @Test
    void endlessStreamIsReadExactlyCapPlusOneBytes() {
        EndlessStream in = new EndlessStream();
        Result<Map<String, String>> r = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> FormBodyReader.read(in));
        assertFailure(r, ErrorCode.PAYLOAD_TOO_LARGE);
        assertEquals(CAP + 1, in.handedOut.get());
    }

    @Test
    void countingStreamWithOversizedBodyReadsNothingBeyondCapPlusOne() {
        byte[] body = bodyOfSize(CAP + 1);
        AtomicInteger handed = new AtomicInteger();
        InputStream in = new ChunkedStream(body, 1000) {
            @Override
            public int read(byte[] b, int off, int len) {
                int n = super.read(b, off, len);
                if (n > 0) {
                    handed.addAndGet(n);
                }
                return n;
            }
        };
        assertFailure(FormBodyReader.read(in), ErrorCode.PAYLOAD_TOO_LARGE);
        assertEquals(CAP + 1, handed.get());
    }

    // ---- failures ----

    @Test
    void ioExceptionImmediatelyIsBadRequest() {
        InputStream in = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("boom");
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                throw new IOException("boom");
            }
        };
        assertFailure(FormBodyReader.read(in), ErrorCode.BAD_REQUEST);
    }

    @Test
    void ioExceptionAfterSomeBytesIsBadRequest() {
        byte[] body = "a=1&b=2".getBytes(StandardCharsets.UTF_8);
        InputStream in = new InputStream() {
            private boolean first = true;

            @Override
            public int read() throws IOException {
                throw new IOException("boom");
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (first) {
                    first = false;
                    System.arraycopy(body, 0, b, off, 3);
                    return 3;
                }
                throw new IOException("boom");
            }
        };
        assertFailure(FormBodyReader.read(in), ErrorCode.BAD_REQUEST);
    }

    @Test
    void nullStreamIsBadRequest() {
        assertFailure(FormBodyReader.read(null), ErrorCode.BAD_REQUEST);
        assertFailure(FormBodyReader.read(null, 8), ErrorCode.BAD_REQUEST);
    }

    @Test
    void streamIsNeverClosed() {
        AtomicInteger closes = new AtomicInteger();
        InputStream ok = new ByteArrayInputStream("a=1".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                super.close();
            }
        };
        assertTrue(FormBodyReader.read(ok).isSuccess());
        EndlessStream endless = new EndlessStream() {
            @Override
            public void close() {
                closes.incrementAndGet();
            }
        };
        assertFalse(FormBodyReader.read(endless).isSuccess());
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("boom");
            }

            @Override
            public void close() {
                closes.incrementAndGet();
            }
        };
        assertFalse(FormBodyReader.read(broken).isSuccess());
        assertEquals(0, closes.get());
    }

    // ---- cap override ----

    @Test
    void capOverrideAcceptsExactlyCapAndRejectsOneMore() {
        byte[] eight = "a=123456".getBytes(StandardCharsets.UTF_8);
        byte[] nine = "a=1234567".getBytes(StandardCharsets.UTF_8);
        assertEquals(8, eight.length);
        assertEquals("123456", FormBodyReader.read(new ByteArrayInputStream(eight), 8).value().get("a"));
        assertFailure(FormBodyReader.read(new ByteArrayInputStream(nine), 8), ErrorCode.PAYLOAD_TOO_LARGE);
    }

    // ---- messages ----

    @Test
    void failureMessagesComeFromHttpErrorMapping() {
        assertEquals(
                HttpErrorMapping.error(ErrorCode.BAD_REQUEST),
                FormBodyReader.read(stream("k=%ZZ")).error());
        assertEquals(
                HttpErrorMapping.error(ErrorCode.PAYLOAD_TOO_LARGE),
                FormBodyReader.read(new ByteArrayInputStream(bodyOfSize(CAP + 1))).error());
    }
}
