package com.airlinemanager.world.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface CountrySpringDataRepository extends JpaRepository<CountryJpaEntity, String> {

    List<CountryJpaEntity> findAllByOrderByNameAsc();
}
