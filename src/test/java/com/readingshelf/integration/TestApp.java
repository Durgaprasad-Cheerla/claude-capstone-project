package com.readingshelf.integration;

import com.readingshelf.Application;
import com.readingshelf.RunningApp;
import com.readingshelf.StartupException;
import com.readingshelf.config.AppConfig;
import com.readingshelf.storage.BookStore;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Integration-test helper: starts the real application on an ephemeral loopback port with a caller
 * supplied temp data file, and offers form-post helpers over a non-redirect-following HttpClient.
 * Refuses null/relative paths, port 8080 and the real default data location.
 */
final class TestApp implements AutoCloseable {

    private static final Path REAL_DEFAULT_DIR =
            Path.of(System.getProperty("user.home"), ".reading-shelf").toAbsolutePath().normalize();

    private final RunningApp app;
    private final HttpClient client;

    private TestApp(RunningApp app) {
        this.app = app;
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /** Starts the app on port 0 using {@code dataFile} (must be an absolute temp path). */
    static TestApp start(Path dataFile) throws StartupException {
        if (dataFile == null || !dataFile.isAbsolute()) {
            throw new IllegalArgumentException("TestApp requires an absolute data file path");
        }
        Path normalized = dataFile.toAbsolutePath().normalize();
        if (normalized.startsWith(REAL_DEFAULT_DIR)) {
            throw new IllegalArgumentException("TestApp must never use the real default data location");
        }
        RunningApp running = Application.start(new AppConfig(0, normalized));
        if (running.port() == AppConfig.DEFAULT_PORT) {
            running.close();
            throw new IllegalStateException("TestApp must never run on port 8080");
        }
        return new TestApp(running);
    }

    /**
     * Starts the app on a specific (non-8080) port, for port-conflict scenarios. Same path guards as
     * {@link #start(Path)}; a startup failure propagates as {@link StartupException}.
     */
    static TestApp startOnPort(Path dataFile, int port) throws StartupException {
        if (dataFile == null || !dataFile.isAbsolute()) {
            throw new IllegalArgumentException("TestApp requires an absolute data file path");
        }
        if (port == AppConfig.DEFAULT_PORT) {
            throw new IllegalArgumentException("TestApp must never use port 8080");
        }
        Path normalized = dataFile.toAbsolutePath().normalize();
        if (normalized.startsWith(REAL_DEFAULT_DIR)) {
            throw new IllegalArgumentException("TestApp must never use the real default data location");
        }
        return new TestApp(Application.start(new AppConfig(port, normalized)));
    }

    /**
     * Starts the app on port 0 with a caller-supplied store (for failure injection). Same guards as
     * {@link #start(Path)}; {@code dataFile} is only used for the path guard and the config.
     */
    static TestApp start(Path dataFile, BookStore store) throws StartupException {
        if (dataFile == null || !dataFile.isAbsolute()) {
            throw new IllegalArgumentException("TestApp requires an absolute data file path");
        }
        Path normalized = dataFile.toAbsolutePath().normalize();
        if (normalized.startsWith(REAL_DEFAULT_DIR)) {
            throw new IllegalArgumentException("TestApp must never use the real default data location");
        }
        RunningApp running = Application.start(new AppConfig(0, normalized), store);
        if (running.port() == AppConfig.DEFAULT_PORT) {
            running.close();
            throw new IllegalStateException("TestApp must never run on port 8080");
        }
        return new TestApp(running);
    }

    /**
     * Sends raw bytes to this app over a plain socket (for Host, chunked and other requests that
     * HttpClient will not produce). The caller must include {@code Connection: close}; the response is
     * read to EOF with a 5 s read timeout. A connection reset after the status line was received is
     * tolerated (the server may reset when it did not consume the whole request body).
     */
    RawResp rawExchange(byte[] request) throws IOException {
        java.io.ByteArrayOutputStream received = new java.io.ByteArrayOutputStream();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port()), 5000);
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            try {
                out.write(request);
                out.flush();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    received.write(buf, 0, n);
                }
            } catch (SocketException e) {
                String soFar = received.toString(StandardCharsets.ISO_8859_1);
                if (!soFar.contains("\r\n")) {
                    throw e;
                }
            }
        }
        return new RawResp(received.toString(StandardCharsets.UTF_8));
    }

    /** Raw HTTP response text: status line, headers, blank line, body. */
    record RawResp(String text) {
        int status() {
            String line = text.substring(0, text.indexOf("\r\n"));
            return Integer.parseInt(line.split(" ")[1]);
        }

        String header(String name) {
            int end = text.indexOf("\r\n\r\n");
            String head = end < 0 ? text : text.substring(0, end);
            for (String line : head.split("\r\n")) {
                int colon = line.indexOf(':');
                if (colon > 0 && line.substring(0, colon).equalsIgnoreCase(name)) {
                    return line.substring(colon + 1).trim();
                }
            }
            return null;
        }

        String body() {
            int end = text.indexOf("\r\n\r\n");
            return end < 0 ? "" : text.substring(end + 4);
        }
    }

    int port() {
        return app.port();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + app.port();
    }

    Path dataFile() {
        return app.dataFile();
    }

    Resp get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(baseUrl() + path)).GET());
    }

    Resp postForm(String path, Map<String, String> fields) throws IOException, InterruptedException {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (body.length() > 0) {
                body.append('&');
            }
            body.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8)).append('=')
                    .append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        }
        return send(HttpRequest.newBuilder(URI.create(baseUrl() + path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)));
    }

    /** POST /books with the given fields; a null status omits the field. */
    Resp addBook(String title, String author, String status) throws IOException, InterruptedException {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("title", title);
        fields.put("author", author);
        if (status != null) {
            fields.put("status", status);
        }
        return postForm("/books", fields);
    }

    Resp updateStatus(long id, String status) throws IOException, InterruptedException {
        return postForm("/books/" + id + "/status", Map.of("status", status));
    }

    /** GETs the Location of a 303 response (relative to this app). */
    Resp followFlash(Resp redirect) throws IOException, InterruptedException {
        String location = redirect.header("Location");
        if (redirect.status() != 303 || location == null) {
            throw new IllegalStateException("Not a 303 redirect: " + redirect.status());
        }
        return get(location);
    }

    private Resp send(HttpRequest.Builder builder) throws IOException, InterruptedException {
        HttpResponse<String> r = client.send(
                builder.timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Resp(r.statusCode(), r.headers().map(), r.body());
    }

    @Override
    public void close() {
        app.close();
    }

    /** One book row parsed from the dashboard table; title and author are still HTML-escaped. */
    record Row(long id, String title, String author, String status) {}

    /** A response: status, headers (names as received) and body text. */
    record Resp(int status, Map<String, List<String>> headers, String body) {

        private static final Pattern ROW = Pattern.compile(
                "<tr data-book-id=\"(\\d+)\"><td class=\"title\">(.*?)</td><td class=\"author\">(.*?)</td>"
                        + "<td class=\"status\">(.*?)</td>");

        String header(String name) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey().equalsIgnoreCase(name) && !e.getValue().isEmpty()) {
                    return e.getValue().get(0);
                }
            }
            return null;
        }

        List<Row> rows() {
            List<Row> out = new ArrayList<>();
            Matcher m = ROW.matcher(body);
            while (m.find()) {
                out.add(new Row(Long.parseLong(m.group(1)), m.group(2), m.group(3), m.group(4)));
            }
            return out;
        }

        /** Row whose escaped title equals {@code escapedTitle}, or null. */
        Row rowByTitle(String escapedTitle) {
            for (Row r : rows()) {
                if (r.title().equals(escapedTitle)) {
                    return r;
                }
            }
            return null;
        }
    }
}
