package com.airlinemanager.auth.adapter.in.web;

import com.airlinemanager.auth.application.port.in.AuthenticatedUser;

record AuthResponse(String userId, String username, String token) {

    static AuthResponse from(AuthenticatedUser user) {
        return new AuthResponse(user.userId().toString(), user.username().value(), user.accessToken());
    }
}
