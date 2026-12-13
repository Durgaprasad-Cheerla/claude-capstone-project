package com.readingshelf.web;

import com.readingshelf.service.BookService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Loopback-only JDK {@link HttpServer} adapter. Binds 127.0.0.1 only, registers one catch-all context
 * and hands every request to a {@link Router} as a transport-neutral {@link WebRequest}.
 *
 * <p>Known limitation: protocol errors the JDK rejects before dispatch (malformed request line, bad
 * Content-Length syntax) are answered by the JDK itself and cannot carry our security headers.
 */
public final class WebServer implements AutoCloseable {

    private static final byte[] LOOPBACK = {127, 0, 0, 1};
    private static final int POOL_SIZE = 4;

    private final HttpServer server;
    private final ExecutorService pool;
    private boolean started;
    private final AtomicBoolean stopped = new AtomicBoolean();

    private WebServer(HttpServer server, ExecutorService pool) {
        this.server = server;
        this.pool = pool;
    }

    /**
     * Binds 127.0.0.1:{@code port} (0 = ephemeral) without starting to serve. A {@code BindException}
     * propagates unchanged. Note: a never-started HttpServer may leave its Selector open until GC;
     * this is harmless, and the listening socket itself is closed by {@link #stop(int)}.
     */
    public static WebServer bind(int port) throws IOException {
        HttpServer server =
                HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(LOOPBACK), port), 0);
        ExecutorService pool = Executors.newFixedThreadPool(POOL_SIZE, new ShelfThreadFactory());
        server.setExecutor(pool);
        return new WebServer(server, pool);
    }

    public int boundPort() {
        return server.getAddress().getPort();
    }

    public void start(BookService service) {
        start(new Router(new RequestGuard(boundPort()), service)::handle);
    }

    /** Test seam: serve with an arbitrary dispatcher. */
    synchronized void start(Function<WebRequest, WebResponse> dispatcher) {
        if (started || stopped.get()) {
            throw new IllegalStateException("WebServer can be started only once and not after stop");
        }
        started = true;
        server.createContext("/", exchange -> handle(exchange, dispatcher));
        server.start();
    }

    /** Idempotent. Closes the listening socket synchronously, then lets in-flight work drain. */
    public void stop(int delaySeconds) {
        if (delaySeconds < 0) {
            throw new IllegalArgumentException("delaySeconds must be >= 0");
        }
        if (!stopped.compareAndSet(false, true)) {
            return;
        }
        boolean wasStarted;
        synchronized (this) {
            wasStarted = started;
        }
        if (!wasStarted) {
            // JDK limitation (observed on JDK 18 / Windows): stop() on a bound but never-started
            // HttpServer does not release the listening socket, and it waits the full delay. Start it
            // with no contexts registered (so it can serve nothing; any request gets a JDK 404), then
            // stop(0) so the port is actually freed.
            server.start();
            server.stop(0);
        } else {
            server.stop(delaySeconds);
        }
        pool.shutdown();
    }

    @Override
    public void close() {
        stop(0);
    }

    // ---- adapter ----

    private static void handle(HttpExchange exchange, Function<WebRequest, WebResponse> dispatcher) {
        try {
            WebRequest request = toRequest(exchange);
            WebResponse response = dispatcher.apply(request);
            write(exchange, response);
        } catch (Throwable t) {
            // Class name and stack trace to the console only; never request content.
            System.err.println("Request handling failed: " + t.getClass().getName());
            t.printStackTrace();
            try {
                if (exchange.getResponseCode() == -1) {
                    write(exchange, WebResponse.minimalServerError());
                }
            } catch (Throwable ignored) {
                // best effort only
            }
        } finally {
            try {
                exchange.close();
            } catch (Throwable ignored) {
                // nothing more can be done
            }
        }
    }

    private static WebRequest toRequest(HttpExchange exchange) {
        Map<String, List<String>> headers = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : exchange.getRequestHeaders().entrySet()) {
            headers.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        return new WebRequest(
                exchange.getRequestMethod(),
                exchange.getRequestURI().getRawPath(),
                exchange.getRequestURI().getRawQuery(),
                headers,
                declaredContentLength(headers),
                exchange.getRequestBody());
    }

    /**
     * Declared body length, or -1 unless there is exactly one Content-Length value, no
     * Transfer-Encoding header, and the value is non-empty ASCII digits that fit in a long.
     */
    static long declaredContentLength(Map<String, List<String>> headers) {
        List<String> lengths = null;
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            String name = e.getKey();
            if (name == null) {
                continue;
            }
            if (name.equalsIgnoreCase("Transfer-Encoding")) {
                return -1;
            }
            if (name.equalsIgnoreCase("Content-Length")) {
                if (lengths != null) {
                    return -1;
                }
                lengths = e.getValue();
            }
        }
        if (lengths == null || lengths.size() != 1 || lengths.get(0) == null) {
            return -1;
        }
        String v = lengths.get(0).trim();
        if (v.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void write(HttpExchange exchange, WebResponse response) throws IOException {
        for (Map.Entry<String, String> h : response.headers().entrySet()) {
            exchange.getResponseHeaders().set(h.getKey(), h.getValue());
        }
        byte[] body = response.body();
        boolean noBody =
                "HEAD".equals(exchange.getRequestMethod()) || response.status() == 303 || body.length == 0;
        if (noBody) {
            exchange.sendResponseHeaders(response.status(), -1);
            return;
        }
        exchange.sendResponseHeaders(response.status(), body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static final class ShelfThreadFactory implements ThreadFactory {
        private final AtomicInteger counter = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "shelf-http-" + counter.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    }
}
