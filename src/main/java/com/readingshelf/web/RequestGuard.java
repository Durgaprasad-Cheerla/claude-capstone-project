package com.readingshelf.web;

import com.readingshelf.domain.AppError;
import com.readingshelf.domain.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure request check over method, headers and declared length. Order, first failure wins:
 * Host (all methods), then for POST only Origin/Sec-Fetch-Site, Content-Type, Content-Length.
 * Never throws; malformed input is a rejection.
 */
public final class RequestGuard {

    public static final int MAX_BODY_BYTES = 16 * 1024;

    private static final String FORM_TYPE = "application/x-www-form-urlencoded";

    private final Set<String> allowedAuthorities;

    /** Construct after binding, with the resolved (actual) port. */
    public RequestGuard(int boundPort) {
        String p = Integer.toString(boundPort);
        this.allowedAuthorities = Set.of("localhost:" + p, "127.0.0.1:" + p, "[::1]:" + p);
    }

    public Optional<AppError> check(String method, Map<String, List<String>> headers, long declaredContentLength) {
        try {
            return doCheck(method, headers, declaredContentLength);
        } catch (RuntimeException e) {
            return forbidden();
        }
    }

    private Optional<AppError> doCheck(String method, Map<String, List<String>> headers, long contentLength) {
        if (method == null || headers == null) {
            return forbidden();
        }
        if (!hostOk(values(headers, "Host"))) {
            return forbidden();
        }
        if (!"POST".equals(method)) {
            return Optional.empty();
        }
        if (!originOk(headers)) {
            return forbidden();
        }
        if (!contentTypeOk(values(headers, "Content-Type"))) {
            return Optional.of(HttpErrorMapping.error(ErrorCode.UNSUPPORTED_MEDIA_TYPE));
        }
        if (contentLength > MAX_BODY_BYTES) {
            return Optional.of(HttpErrorMapping.error(ErrorCode.PAYLOAD_TOO_LARGE));
        }
        return Optional.empty();
    }

    private static Optional<AppError> forbidden() {
        return Optional.of(HttpErrorMapping.error(ErrorCode.FORBIDDEN_ORIGIN));
    }

    /** All values of a header across entries, names matched case-insensitively. */
    private static List<String> values(Map<String, List<String>> headers, String name) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                if (e.getValue() == null) {
                    out.add(null);
                } else {
                    out.addAll(e.getValue());
                }
            }
        }
        return out;
    }

    private static String trimSpTab(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && (s.charAt(start) == ' ' || s.charAt(start) == '\t')) {
            start++;
        }
        while (end > start && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) {
            end--;
        }
        return s.substring(start, end);
    }

    private boolean hostOk(List<String> hosts) {
        if (hosts.size() != 1 || hosts.get(0) == null) {
            return false;
        }
        return allowedAuthorities.contains(trimSpTab(hosts.get(0)).toLowerCase(Locale.ROOT));
    }

    private boolean originOk(Map<String, List<String>> headers) {
        List<String> origins = values(headers, "Origin");
        if (!origins.isEmpty()) {
            if (origins.size() != 1 || origins.get(0) == null) {
                return false;
            }
            String o = trimSpTab(origins.get(0));
            String scheme = "http://";
            if (!o.regionMatches(true, 0, scheme, 0, scheme.length())) {
                return false;
            }
            return allowedAuthorities.contains(o.substring(scheme.length()).toLowerCase(Locale.ROOT));
        }
        List<String> fetch = values(headers, "Sec-Fetch-Site");
        if (fetch.isEmpty()) {
            return true;
        }
        if (fetch.size() != 1 || fetch.get(0) == null) {
            return false;
        }
        String v = trimSpTab(fetch.get(0));
        return v.equalsIgnoreCase("same-origin") || v.equalsIgnoreCase("none");
    }

    private static boolean contentTypeOk(List<String> types) {
        if (types.size() != 1 || types.get(0) == null) {
            return false;
        }
        String v = types.get(0);
        int semi = v.indexOf(';');
        if (semi >= 0) {
            v = v.substring(0, semi);
        }
        return trimSpTab(v).equalsIgnoreCase(FORM_TYPE);
    }
}
