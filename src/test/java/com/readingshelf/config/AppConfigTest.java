package com.readingshelf.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AppConfigTest {

    @TempDir
    Path tmp;

    @Test
    void explicitConstructorAcceptsPortZeroAndNormalizesPath() {
        Path raw = tmp.resolve("a").resolve("..").resolve("books.dat");
        AppConfig config = new AppConfig(0, raw);
        assertEquals(0, config.port());
        assertTrue(config.dataFile().isAbsolute());
        assertEquals(tmp.resolve("books.dat").toAbsolutePath().normalize(), config.dataFile());
    }

    @Test
    void explicitConstructorIgnoresRealSystemProperty() {
        String old = System.getProperty("shelf.port");
        try {
            System.setProperty("shelf.port", "9999");
            AppConfig config = new AppConfig(1234, tmp.resolve("b.dat"));
            assertEquals(1234, config.port());
        } finally {
            if (old == null) {
                System.clearProperty("shelf.port");
            } else {
                System.setProperty("shelf.port", old);
            }
        }
    }

    @Test
    void defaultsWhenNothingIsSet() throws Exception {
        AppConfig config = AppConfig.fromEnvironment(Map.of("user.home", tmp.toString()), Map.of());
        assertEquals(AppConfig.DEFAULT_PORT, config.port());
        assertEquals(8080, config.port());
        assertEquals(
                tmp.resolve(".reading-shelf").resolve("books.dat").toAbsolutePath().normalize(),
                config.dataFile());
    }

    @Test
    void propertyBeatsEnvironment() throws Exception {
        AppConfig config = AppConfig.fromEnvironment(
                Map.of("shelf.port", "9001", "shelf.data", tmp.resolve("p.dat").toString()),
                Map.of("SHELF_PORT", "9002", "SHELF_DATA", tmp.resolve("e.dat").toString()));
        assertEquals(9001, config.port());
        assertEquals(tmp.resolve("p.dat").toAbsolutePath().normalize(), config.dataFile());
    }

    @Test
    void environmentUsedWhenNoProperty() throws Exception {
        AppConfig config = AppConfig.fromEnvironment(
                Map.of("user.home", tmp.toString()),
                Map.of("SHELF_PORT", "9002", "SHELF_DATA", tmp.resolve("e.dat").toString()));
        assertEquals(9002, config.port());
        assertEquals(tmp.resolve("e.dat").toAbsolutePath().normalize(), config.dataFile());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "65535"})
    void boundaryPortsAccepted(String port) throws Exception {
        AppConfig config = AppConfig.fromEnvironment(
                Map.of("shelf.port", port, "user.home", tmp.toString()), Map.of());
        assertEquals(Integer.parseInt(port), config.port());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "0", "65536", "-1", "abc", "", "  ", "+8080", " 8080", "8080 ", "99999999999"
    })
    void invalidPortsRejected(String port) {
        ConfigException ex = assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("shelf.port", port, "user.home", tmp.toString()), Map.of()));
        assertTrue(ex.getMessage().contains("shelf.port"), ex.getMessage());
        assertTrue(ex.getMessage().contains("'" + port + "'"), ex.getMessage());
    }

    @Test
    void invalidEnvironmentPortNamesEnvironmentSetting() {
        ConfigException ex = assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("user.home", tmp.toString()), Map.of("SHELF_PORT", "abc")));
        assertTrue(ex.getMessage().contains("SHELF_PORT"), ex.getMessage());
    }

    @Test
    void badPropertyPortDoesNotFallThroughToValidEnvironment() {
        assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("shelf.port", "abc", "user.home", tmp.toString()),
                Map.of("SHELF_PORT", "9002")));
    }

    @Test
    void blankDataPathRejectedWithoutFallThrough() {
        assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("shelf.data", "  ", "user.home", tmp.toString()),
                Map.of("SHELF_DATA", tmp.resolve("e.dat").toString())));
        assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("user.home", tmp.toString()), Map.of("SHELF_DATA", "")));
    }

    @Test
    void relativeDataPathBecomesAbsoluteNormalizedWithParent() throws Exception {
        AppConfig config = AppConfig.fromEnvironment(
                Map.of("shelf.data", "sub/../books.dat"), Map.of());
        assertTrue(config.dataFile().isAbsolute());
        assertNotNull(config.dataFile().getParent());
        assertEquals(Path.of("books.dat").toAbsolutePath().normalize(), config.dataFile());
        assertTrue(!config.dataFile().toString().contains(".."));
    }

    @Test
    void fromEnvironmentNeverYieldsPortZero() throws Exception {
        assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(
                Map.of("shelf.port", "0", "user.home", tmp.toString()), Map.of()));
        AppConfig config = AppConfig.fromEnvironment(Map.of("user.home", tmp.toString()), Map.of());
        assertNotEquals(0, config.port());
    }

    @Test
    void missingOrBlankUserHomeFailsOnlyWhenDefaultNeeded() throws Exception {
        assertThrows(ConfigException.class, () -> AppConfig.fromEnvironment(Map.of(), Map.of()));
        assertThrows(ConfigException.class,
                () -> AppConfig.fromEnvironment(Map.of("user.home", "  "), Map.of()));
        Path data = tmp.resolve("x.dat");
        AppConfig config = AppConfig.fromEnvironment(Map.of("shelf.data", data.toString()), Map.of());
        assertEquals(data.toAbsolutePath().normalize(), config.dataFile());
    }

    @Test
    void recordHasOnlyPortAndDataFileComponents() {
        List<String> names = Arrays.stream(AppConfig.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
        assertEquals(List.of("port", "dataFile"), names);
    }
}
