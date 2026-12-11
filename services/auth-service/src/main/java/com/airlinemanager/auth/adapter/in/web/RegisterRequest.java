package com.airlinemanager.auth.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

/** Request shape only; domain rules (length, format) are enforced by the value objects. */
record RegisterRequest(@NotBlank String username, @NotBlank String email, @NotBlank String password) {
}
