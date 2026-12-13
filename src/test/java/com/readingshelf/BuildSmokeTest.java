package com.readingshelf;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BuildSmokeTest {

    @Test
    void javaRuntimeIsAtLeast17() {
        assertTrue(Runtime.version().feature() >= 17,
                "Java 17 or newer required, found " + Runtime.version());
    }

    @Test
    void httpServerClassIsLoadable() throws ClassNotFoundException {
        assertNotNull(Class.forName("com.sun.net.httpserver.HttpServer"));
    }
}
