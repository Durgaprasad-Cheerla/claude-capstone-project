package com.readingshelf;

import com.readingshelf.config.AppConfig;
import com.readingshelf.storage.BookStore;
import com.readingshelf.web.WebServer;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/** A started application. {@link #close()} is idempotent and releases {@link #awaitClosed()}. */
public final class RunningApp implements AutoCloseable {

    private static final int STOP_DELAY_SECONDS = 2;

    private final WebServer server;
    private final BookStore store;
    private final AppConfig config;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final CountDownLatch closedLatch = new CountDownLatch(1);

    RunningApp(WebServer server, BookStore store, AppConfig config) {
        this.server = server;
        this.store = store;
        this.config = config;
    }

    public int port() {
        return server.boundPort();
    }

    public Path dataFile() {
        return config.dataFile();
    }

    /** Stops the server (2 s drain), then closes the store, then releases {@link #awaitClosed()}. */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            server.stop(STOP_DELAY_SECONDS);
        } finally {
            try {
                store.close();
            } finally {
                closedLatch.countDown();
            }
        }
    }

    /** Blocks until {@link #close()} has run. */
    void awaitClosed() throws InterruptedException {
        closedLatch.await();
    }
}
