package com.readingshelf.storage;

import com.readingshelf.domain.Book;
import java.util.List;

/** Books in stored order plus the next id to allocate. */
public record LoadResult(List<Book> books, long nextId) {
    public LoadResult {
        books = List.copyOf(books);
    }
}
