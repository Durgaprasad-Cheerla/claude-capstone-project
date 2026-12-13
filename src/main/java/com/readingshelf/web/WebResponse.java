package com.readingshelf.web;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable response value. Every factory includes the security headers. */
public record WebResponse(int status, Map<String, String> headers, byte[] body) {

    public WebResponse {
        headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    public static WebResponse html(int status, String html) {
        Map<String, String> h = new LinkedHashMap<>(HttpErrorMapping.securityHeaders());
        h.put("Content-Type", "text/html; charset=utf-8");
        return new WebResponse(status, h, html.getBytes(StandardCharsets.UTF_8));
    }

    /** 303 See Other to a fixed, app-generated location; empty body. */
    public static WebResponse redirect(String location) {
        Map<String, String> h = new LinkedHashMap<>(HttpErrorMapping.securityHeaders());
        h.put("Location", location);
        return new WebResponse(303, h, new byte[0]);
    }

    /** Last-resort fixed 500 used only when rendering the error page itself fails. */
    public static WebResponse minimalServerError() {
        Map<String, String> h = new LinkedHashMap<>(HttpErrorMapping.securityHeaders());
        h.put("Content-Type", "text/plain; charset=utf-8");
        return new WebResponse(
                500, h, "Something went wrong. Please try again.".getBytes(StandardCharsets.UTF_8));
    }

    public WebResponse withHeader(String name, String value) {
        Map<String, String> h = new LinkedHashMap<>(headers);
        h.put(name, value);
        return new WebResponse(status, h, body);
    }
}
