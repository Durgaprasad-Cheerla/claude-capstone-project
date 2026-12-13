package com.readingshelf.domain;

import java.util.Objects;

/** Either a success value or an {@link AppError}. */
public sealed interface Result<T> permits Result.Success, Result.Failure {

    record Success<T>(T value) implements Result<T> { }

    record Failure<T>(AppError error) implements Result<T> {
        public Failure {
            Objects.requireNonNull(error, "error");
        }
    }

    static <T> Result<T> success(T value) {
        return new Success<>(value);
    }

    static <T> Result<T> failure(AppError error) {
        return new Failure<>(error);
    }

    default boolean isSuccess() {
        return this instanceof Success;
    }

    default T value() {
        if (this instanceof Success<T> s) {
            return s.value();
        }
        throw new IllegalStateException("Result is a failure");
    }

    default AppError error() {
        if (this instanceof Failure<T> f) {
            return f.error();
        }
        throw new IllegalStateException("Result is a success");
    }
}
