package com.readingshelf.storage;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import com.readingshelf.domain.Book;

/**
 * File-backed {@link BookStore}. {@link #load()} takes an exclusive lock on a sibling
 * {@code books.dat.lock} file (kept until {@link #close()}), probes that the data directory is
 * writable, then strictly reads the data file. {@code load()} never writes, moves, truncates or
 * deletes the data file; a missing data file is not created. Saving is added in a later task.
 */
public final class FileBookStore implements BookStore {

    private final Path dataFile;
    private final Path lockFile;

    private FileChannel lockChannel;
    private FileLock lock;

    public FileBookStore(Path dataFile) {
        this.dataFile = dataFile.toAbsolutePath().normalize();
        this.lockFile = this.dataFile.resolveSibling(this.dataFile.getFileName() + ".lock");
    }

    @Override
    public synchronized LoadResult load() throws StorageException {
        if (lock != null) {
            throw new IllegalStateException("load() was already called on this store.");
        }
        Path dir = dataFile.getParent();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new StorageException(
                    StorageException.Kind.UNWRITABLE, "The data directory cannot be created.", e);
        }
        acquireLock();
        try {
            probeWritable(dir);
            return readAndDecode();
        } catch (StorageException | RuntimeException e) {
            releaseLock();
            throw e;
        }
    }

    @Override
    public void save(List<Book> books) throws StorageException {
        throw new UnsupportedOperationException("save is implemented in T-07");
    }

    @Override
    public synchronized void close() {
        releaseLock();
    }

    private void acquireLock() throws StorageException {
        FileChannel ch;
        try {
            ch =
                    FileChannel.open(
                            lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        } catch (IOException e) {
            throw new StorageException(
                    StorageException.Kind.UNWRITABLE, "The lock file cannot be opened.", e);
        }
        FileLock l;
        try {
            l = ch.tryLock();
        } catch (OverlappingFileLockException e) {
            closeQuietly(ch);
            throw inUse();
        } catch (IOException e) {
            closeQuietly(ch);
            throw new StorageException(
                    StorageException.Kind.UNWRITABLE, "The lock file cannot be locked.", e);
        }
        if (l == null) {
            closeQuietly(ch);
            throw inUse();
        }
        lockChannel = ch;
        lock = l;
    }

    private static StorageException inUse() {
        return new StorageException(
                StorageException.Kind.IN_USE, "The data file is in use by another instance.");
    }

    private void probeWritable(Path dir) throws StorageException {
        Path probe = dir.resolve(dataFile.getFileName() + ".probe-" + System.nanoTime());
        try {
            Files.createFile(probe);
            Files.delete(probe);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(probe);
            } catch (IOException ignored) {
                // best effort; the probe name is unique and the original failure is reported
            }
            throw new StorageException(
                    StorageException.Kind.UNWRITABLE, "The data directory is not writable.", e);
        }
        if (Files.isRegularFile(dataFile) && !Files.isWritable(dataFile)) {
            throw new StorageException(
                    StorageException.Kind.UNWRITABLE, "The data file is not writable.");
        }
    }

    private LoadResult readAndDecode() throws StorageException {
        if (Files.notExists(dataFile)) {
            return new LoadResult(List.of(), 1);
        }
        if (Files.isDirectory(dataFile)) {
            throw new StorageException(
                    StorageException.Kind.UNREADABLE, "The data file path is a directory.");
        }
        byte[] data;
        try {
            data = Files.readAllBytes(dataFile);
        } catch (IOException e) {
            throw new StorageException(
                    StorageException.Kind.UNREADABLE, "The data file cannot be read.", e);
        }
        return BookFileCodec.decode(data);
    }

    private void releaseLock() {
        FileLock l = lock;
        FileChannel ch = lockChannel;
        lock = null;
        lockChannel = null;
        if (l != null) {
            try {
                if (l.isValid()) {
                    l.release();
                }
            } catch (IOException ignored) {
                // closing the channel below releases the lock anyway
            }
        }
        if (ch != null) {
            closeQuietly(ch);
        }
    }

    private static void closeQuietly(FileChannel ch) {
        try {
            ch.close();
        } catch (IOException ignored) {
            // nothing useful to do
        }
    }
}
