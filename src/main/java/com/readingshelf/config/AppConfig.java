package com.readingshelf.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Startup configuration: listening port and data file. The bind address is fixed elsewhere
 * (loopback only) and is deliberately not configurable.
 *
 * <p>The canonical constructor is the explicit (test) path: it reads no system property or
 * environment variable and accepts port 0 (ephemeral port). {@link #fromEnvironment()} never
 * yields port 0.
 */
public record AppConfig(int port, Path dataFile) {

    public static final int DEFAULT_PORT = 8080;

    static final String PORT_PROPERTY = "shelf.port";
    static final String PORT_ENV = "SHELF_PORT";
    static final String DATA_PROPERTY = "shelf.data";
    static final String DATA_ENV = "SHELF_DATA";

    public AppConfig {
        Objects.requireNonNull(dataFile, "dataFile");
        dataFile = dataFile.toAbsolutePath().normalize();
    }

    /** Resolves configuration from the real system properties and environment. */
    public static AppConfig fromEnvironment() throws ConfigException {
        Map<String, String> props = new HashMap<>();
        for (String name : System.getProperties().stringPropertyNames()) {
            props.put(name, System.getProperty(name));
        }
        return fromEnvironment(props, System.getenv());
    }

    /**
     * Resolves configuration from the given maps. Precedence: property, then environment, then
     * default. A present-but-blank value counts as set and is invalid (no fall-through).
     */
    public static AppConfig fromEnvironment(Map<String, String> properties, Map<String, String> env)
            throws ConfigException {
        return new AppConfig(resolvePort(properties, env), resolveDataFile(properties, env));
    }

    private static int resolvePort(Map<String, String> properties, Map<String, String> env)
            throws ConfigException {
        String name = PORT_PROPERTY;
        String raw = properties.get(PORT_PROPERTY);
        if (raw == null) {
            name = PORT_ENV;
            raw = env.get(PORT_ENV);
        }
        if (raw == null) {
            return DEFAULT_PORT;
        }
        return parsePort(name, raw);
    }

    private static int parsePort(String name, String raw) throws ConfigException {
        boolean digitsOnly = !raw.isEmpty();
        for (int i = 0; i < raw.length() && digitsOnly; i++) {
            char c = raw.charAt(i);
            digitsOnly = c >= '0' && c <= '9';
        }
        if (digitsOnly) {
            try {
                int port = Integer.parseInt(raw);
                if (port >= 1 && port <= 65535) {
                    return port;
                }
            } catch (NumberFormatException overlong) {
                // falls through to the error below
            }
        }
        throw new ConfigException(
                "Invalid port in " + name + ": '" + raw + "' (expected a whole number from 1 to 65535)");
    }

    private static Path resolveDataFile(Map<String, String> properties, Map<String, String> env)
            throws ConfigException {
        String name = DATA_PROPERTY;
        String raw = properties.get(DATA_PROPERTY);
        if (raw == null) {
            name = DATA_ENV;
            raw = env.get(DATA_ENV);
        }
        try {
            if (raw != null) {
                if (raw.isBlank()) {
                    throw new ConfigException("Data file path in " + name + " must not be blank");
                }
                return Path.of(raw);
            }
            String home = properties.get("user.home");
            if (home == null || home.isBlank()) {
                throw new ConfigException(
                        "Cannot determine default data file: user.home is missing or blank;"
                                + " set " + DATA_PROPERTY + " or " + DATA_ENV);
            }
            return Path.of(home).resolve(".reading-shelf").resolve("books.dat");
        } catch (InvalidPathException e) {
            throw new ConfigException("Invalid data file path: " + e.getMessage(), e);
        }
    }
}
