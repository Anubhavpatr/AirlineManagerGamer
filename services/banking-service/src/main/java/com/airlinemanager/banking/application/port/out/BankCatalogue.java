package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;

import java.util.List;
import java.util.Optional;

/** The banks: reference data seeded by migration, read-only. */
public interface BankCatalogue {

    /** Every bank, in display order (starter bank first). */
    List<Bank> findAll();

    Optional<Bank> findById(BankId id);
}
