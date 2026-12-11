package com.airlinemanager.auth.application.port.in;

import com.airlinemanager.auth.domain.model.UserId;
import com.airlinemanager.auth.domain.model.Username;

/** Result of registering or logging in: who the user is plus a signed access token. */
public record AuthenticatedUser(UserId userId, Username username, String accessToken) {
}
