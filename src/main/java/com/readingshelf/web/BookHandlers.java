package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.Book;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.domain.Result;
import com.readingshelf.service.BookService;
import com.readingshelf.web.HtmlRenderer.FormValues;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;

/** Pure request handlers: no sockets, no guard, no routing. Stateless apart from the service. */
final class BookHandlers {

    private final BookService service;

    BookHandlers(BookService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    /** GET /. Flash code comes from the RAW query only, never percent-decoded. */
    WebResponse dashboard(String rawQuery) {
        String html = HtmlRenderer.render(service.list(), null, flashCode(rawQuery), null);
        return WebResponse.html(200, html);
    }

    /** POST /books. */
    WebResponse addBook(InputStream body) {
        Result<Map<String, String>> form = FormBodyReader.read(body);
        if (!form.isSuccess()) {
            return fail(form.error(), null);
        }
        Map<String, String> f = form.value();
        Result<Book> result = service.addBook(f.get("title"), f.get("author"), f.get("status"));
        if (result.isSuccess()) {
            return WebResponse.redirect("/?msg=added");
        }
        AppError error = result.error();
        FormValues repopulate = null;
        if (error.code() == ErrorCode.VALIDATION_FAILED
                || error.code() == ErrorCode.DUPLICATE_BOOK
                || error.code() == ErrorCode.STORAGE_WRITE_FAILED) {
            repopulate = new FormValues(
                    orEmpty(f.get("title")), orEmpty(f.get("author")), orEmpty(f.get("status")));
        }
        return fail(error, repopulate);
    }

    /** POST /books/{id}/status. The id is parsed before the body is read. */
    WebResponse updateStatus(String rawId, InputStream body) {
        long id = parseId(rawId);
        if (id <= 0) {
            return fail(HttpErrorMapping.error(ErrorCode.BOOK_NOT_FOUND), null);
        }
        Result<Map<String, String>> form = FormBodyReader.read(body);
        if (!form.isSuccess()) {
            return fail(form.error(), null);
        }
        Result<Book> result = service.updateStatus(id, form.value().get("status"));
        if (result.isSuccess()) {
            return WebResponse.redirect("/?msg=updated");
        }
        return fail(result.error(), null);
    }

    /** Dashboard re-rendered with the error and the mapped status; list is read at response time. */
    WebResponse fail(AppError error, FormValues form) {
        try {
            String html = HtmlRenderer.render(service.list(), error, null, form);
            return WebResponse.html(HttpErrorMapping.status(error.code()), html);
        } catch (RuntimeException e) {
            return WebResponse.minimalServerError();
        }
    }

    /** Returns the positive id, or -1 when not ASCII digits, overflowing, or not positive. */
    static long parseId(String raw) {
        if (raw == null || raw.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        try {
            long id = Long.parseLong(raw);
            return id > 0 ? id : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** First {@code msg} pair in the raw query, literal key match, no decoding; null if absent. */
    static String flashCode(String rawQuery) {
        if (rawQuery == null) {
            return null;
        }
        int start = 0;
        int length = rawQuery.length();
        while (start <= length) {
            int amp = rawQuery.indexOf('&', start);
            int end = amp < 0 ? length : amp;
            String pair = rawQuery.substring(start, end);
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (key.equals("msg")) {
                return eq < 0 ? "" : pair.substring(eq + 1);
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return null;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
