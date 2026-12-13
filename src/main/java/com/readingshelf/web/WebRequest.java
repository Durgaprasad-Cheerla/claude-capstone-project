package com.readingshelf.web;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * Transport-neutral view of one HTTP request, so routing and handlers can be tested without sockets.
 * Path and query are the raw, still percent-encoded strings; {@code declaredContentLength} is -1 when
 * unknown (for example chunked).
 */
public record WebRequest(
        String method,
        String rawPath,
        String rawQuery,
        Map<String, List<String>> headers,
        long declaredContentLength,
        InputStream body) {}
