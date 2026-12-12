package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.BankCatalogue;
import com.airlinemanager.banking.domain.model.Bank;
import com.airlinemanager.banking.domain.model.BankId;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** The banks from the {@code bank} table (five rows, so no cache). */
@Repository
class BankCatalogueAdapter implements BankCatalogue {

    private final BankSpringDataRepository repository;

    BankCatalogueAdapter(BankSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<Bank> findAll() {
        return repository.findAllByOrderBySortOrderAsc().stream().map(BankCatalogueAdapter::toDomain).toList();
    }

    @Override
    public Optional<Bank> findById(BankId id) {
        return repository.findById(id.code()).map(BankCatalogueAdapter::toDomain);
    }

    private static Bank toDomain(BankJpaEntity e) {
        return new Bank(new BankId(e.getBankId()), e.getName(), e.getUnlockResearchId(), e.getMaxOutstanding(),
                Arrays.stream(e.getTermsWeeks()).boxed().toList(), e.getMinRateBp(), e.getMaxRateBp());
    }
}
