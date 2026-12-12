package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.util.function.Function;

/** One value per {@link SeatClass}. */
public record PerClass<T>(T economy, T business, T first) {

    public PerClass {
        Preconditions.requireNonNull(economy, "operations.invalid_per_class", "economy is required");
        Preconditions.requireNonNull(business, "operations.invalid_per_class", "business is required");
        Preconditions.requireNonNull(first, "operations.invalid_per_class", "first is required");
    }

    public static <T> PerClass<T> of(Function<SeatClass, T> value) {
        return new PerClass<>(value.apply(SeatClass.ECONOMY), value.apply(SeatClass.BUSINESS),
                value.apply(SeatClass.FIRST));
    }

    public T get(SeatClass seatClass) {
        return switch (seatClass) {
            case ECONOMY -> economy;
            case BUSINESS -> business;
            case FIRST -> first;
        };
    }

    public <R> PerClass<R> map(Function<T, R> f) {
        return new PerClass<>(f.apply(economy), f.apply(business), f.apply(first));
    }
}
