package com.airlinemanager.outbox;

import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;

/**
 * Adds this package to the auto-configuration packages so Spring Boot's JPA entity scan picks up
 * {@link OutboxEventEntity} and {@link ProcessedEventEntity}. A service that declares its own
 * {@code @EntityScan} must list {@code com.airlinemanager.outbox} explicitly.
 */
@AutoConfiguration(before = HibernateJpaAutoConfiguration.class)
@ConditionalOnClass(name = "jakarta.persistence.EntityManagerFactory")
@Import(OutboxEntityScanAutoConfiguration.Registrar.class)
public class OutboxEntityScanAutoConfiguration {

    static class Registrar implements ImportBeanDefinitionRegistrar {
        @Override
        public void registerBeanDefinitions(AnnotationMetadata metadata, BeanDefinitionRegistry registry) {
            AutoConfigurationPackages.register(registry, OutboxEventEntity.class.getPackageName());
        }
    }
}
