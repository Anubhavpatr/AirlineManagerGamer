package com.airlinemanager.operations.adapter.in.web;

import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.PerClass;

/** {@code { economy, business, first }}: the shape of every per-class value in this API. */
record PerClassDto<T>(T economy, T business, T first) {

    static <T> PerClassDto<T> of(PerClass<T> values) {
        return new PerClassDto<>(values.economy(), values.business(), values.first());
    }

    static PerClassDto<Long> of(Fares fares) {
        return new PerClassDto<>(fares.economy(), fares.business(), fares.first());
    }
}
