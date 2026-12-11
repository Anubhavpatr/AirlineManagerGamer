package com.airlinemanager.auth.application.port.out;

import com.airlinemanager.auth.domain.model.UserAccount;

public interface AccessTokenIssuer {

    /** Issues a signed access token whose subject is the user id. */
    String issueFor(UserAccount account);
}
