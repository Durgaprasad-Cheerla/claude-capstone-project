package com.readingshelf.storage;

import com.readingshelf.domain.Book;
import java.util.List;

/** Persistence seam for the book list. Implementations are added in later tasks. */
public interface BookStore extends AutoCloseable {

    LoadResult load() throws StorageException;

    void save(List<Book> books) throws StorageException;

    @Override
    void close();
}
