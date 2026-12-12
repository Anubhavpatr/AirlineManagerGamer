package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;

import java.util.List;

/** {@code GET /api/banking/banks}: every bank, in display order. */
public interface GetBanksQuery {

    List<BankView> banks(PlayerId playerId);
}
