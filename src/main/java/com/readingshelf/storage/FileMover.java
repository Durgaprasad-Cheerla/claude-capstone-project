package com.readingshelf.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Test seam for the final replace step of a save. */
@FunctionalInterface
interface FileMover {

    /** Default: atomically move {@code source} over {@code target}, replacing it if present. */
    FileMover DEFAULT =
            (source, target) ->
                    Files.move(
                            source,
                            target,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);

    void move(Path source, Path target) throws IOException;
}
