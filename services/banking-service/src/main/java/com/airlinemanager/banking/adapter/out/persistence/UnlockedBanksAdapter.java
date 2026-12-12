package com.airlinemanager.banking.adapter.out.persistence;

import com.airlinemanager.banking.application.port.out.UnlockedBanks;
import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Set;
import java.util.stream.Collectors;

@Repository
class UnlockedBanksAdapter implements UnlockedBanks {

    private final UnlockedBankSpringDataRepository repository;

    UnlockedBanksAdapter(UnlockedBankSpringDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<BankId> findByPlayer(PlayerId playerId) {
        return repository.findByPlayerId(playerId.value()).stream().map(e -> new BankId(e.getBankId()))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public boolean unlock(PlayerId playerId, BankId bankId, String researchId, Instant unlockedAt) {
        return repository.insertIfAbsent(playerId.value(), bankId.code(), researchId, unlockedAt) == 1;
    }
}
