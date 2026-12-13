package com.readingshelf;

import com.readingshelf.config.AppConfig;
import com.readingshelf.service.BookService;
import com.readingshelf.storage.BookStore;
import com.readingshelf.storage.FileBookStore;
import com.readingshelf.storage.LoadResult;
import com.readingshelf.storage.StorageException;
import com.readingshelf.web.WebServer;
import java.io.IOException;
import java.net.BindException;

/**
 * Composition root. Startup order: bind the port (not serving), load the store (lock, probe, read),
 * create the service, then start serving. Any failure after the bind closes the server (freeing the
 * port) and the store before the failure is reported. This class never prints.
 */
public final class Application {

    public static final int EXIT_OK = 0;
    public static final int EXIT_STORAGE = 1;
    public static final int EXIT_PORT = 2;
    public static final int EXIT_CONFIG = 3;
    public static final int EXIT_IN_USE = 4;

    private Application() {}

    public static RunningApp start(AppConfig config) throws StartupException {
        return start(config, new FileBookStore(config.dataFile()));
    }

    public static RunningApp start(AppConfig config, BookStore store) throws StartupException {
        WebServer server;
        try {
            server = WebServer.bind(config.port());
        } catch (BindException e) {
            store.close();
            throw new StartupException(
                    EXIT_PORT,
                    "Port " + config.port() + " is already in use. Set SHELF_PORT or -Dshelf.port"
                            + " to choose a different port.",
                    e);
        } catch (IOException e) {
            store.close();
            throw new StartupException(
                    EXIT_PORT, "Could not open port " + config.port() + ": " + e.getMessage(), e);
        } catch (RuntimeException e) {
            store.close();
            throw unexpected(e);
        }

        try {
            LoadResult loaded;
            try {
                loaded = store.load();
            } catch (StorageException e) {
                throw storageFailure(config, e);
            }
            BookService service = new BookService(loaded, store);
            server.start(service);
            return new RunningApp(server, store, config);
        } catch (StartupException e) {
            cleanUp(server, store);
            throw e;
        } catch (RuntimeException e) {
            cleanUp(server, store);
            throw unexpected(e);
        }
    }

    private static StartupException storageFailure(AppConfig config, StorageException e) {
        if (e.kind() == StorageException.Kind.IN_USE) {
            return new StartupException(
                    EXIT_IN_USE,
                    "The data file is in use by another Reading Shelf instance (lock file: "
                            + config.dataFile() + ".lock). Stop the other instance or choose a"
                            + " different data file with SHELF_DATA or -Dshelf.data.",
                    e);
        }
        return new StartupException(
                EXIT_STORAGE,
                e.getMessage() + " Data file: " + config.dataFile()
                        + ". The data file was left untouched.",
                e);
    }

    private static StartupException unexpected(RuntimeException e) {
        return new StartupException(
                EXIT_STORAGE, "Startup failed: " + e.getClass().getSimpleName(), e);
    }

    private static void cleanUp(WebServer server, BookStore store) {
        try {
            server.close();
        } catch (RuntimeException ignored) {
            // the original failure is what gets reported
        } finally {
            try {
                store.close();
            } catch (RuntimeException ignored) {
                // the original failure is what gets reported
            }
        }
    }
}
