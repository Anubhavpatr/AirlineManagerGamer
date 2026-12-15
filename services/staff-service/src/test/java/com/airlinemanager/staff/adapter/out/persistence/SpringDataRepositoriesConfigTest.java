package com.airlinemanager.staff.adapter.out.persistence;

import com.airlinemanager.staff.StaffServiceApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every Spring Data repository is a bean, the nested ones too, and its JPQL is valid. Runs in the normal build:
 * Hibernate starts without a database connection.
 */
class SpringDataRepositoriesConfigTest {

    @AutoConfigurationPackage(basePackageClasses = StaffServiceApplication.class)
    @Import(SpringDataRepositoriesConfig.class)
    static class PersistenceOnly {
    }

    @Test
    void nestedRepositoriesAreBeans() {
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
                    for (Class<?> repository : List.of(PayrollSpringDataRepositories.Cursors.class, PayrollSpringDataRepositories.Days.class,
                WorkforceSpringDataRepositories.Workforces.class, WorkforceSpringDataRepositories.Hirings.class,
                WorkforceSpringDataRepositories.Trainings.class, ResearchPerkSpringDataRepository.class)) {
                        assertThat(context).hasSingleBean(repository);
                    }
                });
    }
}
