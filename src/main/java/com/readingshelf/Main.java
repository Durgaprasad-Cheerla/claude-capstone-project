package com.readingshelf;

import com.readingshelf.config.AppConfig;
import com.readingshelf.config.ConfigException;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;

/** Process entry point. All logic lives in {@link #run} so tests never call {@code System.exit}. */
public final class Main {

    /** Blocks while the app is running; returns when the process should shut down. */
    @FunctionalInterface
    interface Awaiter {
        void await(RunningApp app) throws InterruptedException;
    }

    private Main() {}

    public static void main(String[] args) {
        Map<String, String> props = new HashMap<>();
        for (String name : System.getProperties().stringPropertyNames()) {
            props.put(name, System.getProperty(name));
        }
        int code =
                run(
                        props,
                        System.getenv(),
                        System.out,
                        System.err,
                        app -> {
                            Runtime.getRuntime()
                                    .addShutdownHook(new Thread(app::close, "shelf-shutdown"));
                            app.awaitClosed();
                        });
        if (code != Application.EXIT_OK) {
            System.exit(code);
        }
    }

    static int run(
            Map<String, String> props,
            Map<String, String> env,
            PrintStream out,
            PrintStream err,
            Awaiter awaiter) {
        AppConfig config;
        try {
            config = AppConfig.fromEnvironment(props, env);
        } catch (ConfigException e) {
            err.println("Invalid configuration: " + e.getMessage());
            return Application.EXIT_CONFIG;
        }
        RunningApp app;
        try {
            app = Application.start(config);
        } catch (StartupException e) {
            err.println("Reading Shelf cannot start: " + e.getMessage());
            return e.exitCode();
        }
        boolean interrupted = false;
        try {
            out.println("Reading Shelf running at http://localhost:" + app.port() + "/");
            out.println("Data file: " + app.dataFile());
            out.flush();
            awaiter.await(app);
        } catch (InterruptedException e) {
            interrupted = true;
        } finally {
            // Close first: a set interrupt flag would cut the server's drain wait short.
            app.close();
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        return Application.EXIT_OK;
    }
}
