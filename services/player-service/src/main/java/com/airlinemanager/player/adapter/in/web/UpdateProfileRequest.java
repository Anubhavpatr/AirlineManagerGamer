package com.airlinemanager.player.adapter.in.web;

import jakarta.validation.constraints.NotNull;

/** Full replacement of the editable profile. {@code avatarUrl} null or absent removes the avatar. */
record UpdateProfileRequest(@NotNull String displayName, String avatarUrl) {
}
