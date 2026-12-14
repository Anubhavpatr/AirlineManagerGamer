package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;

/** The player's credit rating, capacity and judgements. Reads only (a player never seen has score 25). */
public interface GetRatingQuery {

    int MAX_JUDGEMENTS = 10;

    RatingView rating(PlayerId playerId);
}
