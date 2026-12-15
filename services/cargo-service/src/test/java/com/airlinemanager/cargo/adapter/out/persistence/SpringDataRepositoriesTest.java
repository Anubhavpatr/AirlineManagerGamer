package com.airlinemanager.cargo.adapter.out.persistence;

import com.airlinemanager.cargo.CargoServiceApplication;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Every Spring Data repository is a bean, its JPQL is valid and every entity maps. Runs in the normal build: Hibernate
 * starts without a database connection.
 */
class SpringDataRepositoriesTest {

    @AutoConfigurationPackage(basePackageClasses = CargoServiceApplication.class)
    static class PersistenceOnly {
    }

    @Test
    void everyRepositoryIsABean() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class))
                .withUserConfiguration(PersistenceOnly.class)
                .withPropertyValues("spring.datasource.url=jdbc:postgresql://localhost:1/never_connected",
                        "spring.jpa.hibernate.ddl-auto=none",
                        "spring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false",
                        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    for (Class<?> repository : List.of(CargoRouteSpringDataRepository.class,
                            CargoRatePeriodSpringDataRepository.class, FreighterSegmentSpringDataRepository.class,
                            CargoUnlockSpringDataRepository.class, CargoServicesSpringDataRepository.class,
                            CargoServiceSettingSpringDataRepository.class, CargoCursorSpringDataRepository.class,
                            CargoDaySpringDataRepository.class, GameClockSpringDataRepository.class)) {
                        assertThat(context).hasSingleBean(repository);
                    }
                });
    }
}
