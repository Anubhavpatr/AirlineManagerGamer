package com.airlinemanager.banking.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface BankSpringDataRepository extends JpaRepository<BankJpaEntity, String> {

    List<BankJpaEntity> findAllByOrderBySortOrderAsc();
}
