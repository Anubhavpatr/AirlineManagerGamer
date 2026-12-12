package com.airlinemanager.joblease;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.util.UUID;

/** Registers {@link JobLeases} when the service has JPA. The table comes from the service's Flyway migration. */
@AutoConfiguration(after = HibernateJpaAutoConfiguration.class)
@ConditionalOnBean({EntityManagerFactory.class, PlatformTransactionManager.class})
public class JobLeaseAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JobLeases jobLeases(EntityManagerFactory entityManagerFactory, PlatformTransactionManager transactionManager,
                               Environment environment) {
        EntityManager entityManager = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
        // The system clock on purpose, not the service's Clock bean: lease timing is infrastructure,
        // and a test clock moved for game logic must not strand a lease in the future.
        return new JobLeases(entityManager, transactionManager, Clock.systemUTC(),
                processOwner(environment.getProperty("spring.application.name", "app")));
    }

    /** {@code <app>:<random uuid>}: unique per process, readable in the table. */
    static String processOwner(String application) {
        String prefix = application.length() > 60 ? application.substring(0, 60) : application;
        return prefix + ":" + UUID.randomUUID();
    }
}
