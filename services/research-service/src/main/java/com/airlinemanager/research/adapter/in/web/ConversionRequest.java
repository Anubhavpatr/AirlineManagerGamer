package com.airlinemanager.research.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** {@code POST /api/research/lab/conversions}: the R$ to convert. The range is a domain rule (400 with its own code). */
record ConversionRequest(@NotNull Long rp) {
}
