package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import com.readingshelf.service.BookService;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure request dispatcher: guard first, then exact case-sensitive routing on the raw path, then
 * method check, then the handler. Stateless; thread safety comes from {@link BookService}.
 */
public final class Router {

    private static final Pattern STATUS_PATH = Pattern.compile("^/books/([^/]+)/status$");

    private final RequestGuard guard;
    private final BookHandlers handlers;

    public Router(RequestGuard guard, BookService service) {
        this.guard = guard;
        this.handlers = new BookHandlers(service);
    }

    public WebResponse handle(WebRequest request) {
        try {
            return dispatch(request);
        } catch (Exception e) {
            // Class name and stack trace to the console only; never request content.
            System.err.println("Request handling failed: " + e.getClass().getName());
            e.printStackTrace();
            return handlers.fail(HttpErrorMapping.error(ErrorCode.INTERNAL_ERROR), null);
        }
    }

    private WebResponse dispatch(WebRequest request) {
        Optional<AppError> rejected =
                guard.check(request.method(), request.headers(), request.declaredContentLength());
        if (rejected.isPresent()) {
            return handlers.fail(rejected.get(), null);
        }

        String path = request.rawPath();
        String method = request.method();
        if ("/".equals(path)) {
            if (!"GET".equals(method)) {
                return notAllowed("GET");
            }
            return handlers.dashboard(request.rawQuery());
        }
        if ("/books".equals(path)) {
            if (!"POST".equals(method)) {
                return notAllowed("POST");
            }
            return handlers.addBook(request.body());
        }
        Matcher m = path == null ? null : STATUS_PATH.matcher(path);
        if (m != null && m.matches()) {
            if (!"POST".equals(method)) {
                return notAllowed("POST");
            }
            return handlers.updateStatus(m.group(1), request.body());
        }
        return handlers.fail(HttpErrorMapping.error(ErrorCode.ROUTE_NOT_FOUND), null);
    }

    private WebResponse notAllowed(String allow) {
        return handlers
                .fail(HttpErrorMapping.error(ErrorCode.METHOD_NOT_ALLOWED), null)
                .withHeader(HttpErrorMapping.ALLOW, allow);
    }
}
