package com.airlinemanager.auth.adapter.in.web;

import jakarta.validation.constraints.NotBlank;

record LoginRequest(@NotBlank String username, @NotBlank String password) {
}
