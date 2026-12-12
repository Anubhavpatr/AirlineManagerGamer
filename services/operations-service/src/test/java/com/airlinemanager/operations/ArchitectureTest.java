package com.airlinemanager.operations;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Enforces ARCHITECTURE.md sections 2, 4 and 9 for this service. Copy into every new service. */
@AnalyzeClasses(packages = "com.airlinemanager.operations", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String BASE = "com.airlinemanager.operations";

    @ArchTest
    static final ArchRule domainIsPureJava = classes()
            .that().resideInAPackage(BASE + ".domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(
                    BASE + ".domain..", "com.airlinemanager.domaincore..", "java..")
            .because("the domain layer has zero framework dependencies");

    @ArchTest
    static final ArchRule layers = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Domain").definedBy(BASE + ".domain..")
            .layer("Application").definedBy(BASE + ".application..")
            .layer("Adapter").definedBy(BASE + ".adapter..")
            .layer("Config").definedBy(BASE + ".config..")
            .whereLayer("Config").mayNotBeAccessedByAnyLayer()
            .whereLayer("Adapter").mayOnlyBeAccessedByLayers("Config")
            .whereLayer("Application").mayOnlyBeAccessedByLayers("Adapter", "Config")
            .whereLayer("Domain").mayOnlyBeAccessedByLayers("Application", "Adapter", "Config");

    @ArchTest
    static final ArchRule applicationUsesOnlyTransactionalFromSpring = classes()
            .that().resideInAPackage(BASE + ".application..")
            .should().onlyDependOnClassesThat().resideInAnyPackage(
                    BASE + ".application..", BASE + ".domain..", "com.airlinemanager.domaincore..",
                    "java..", "org.springframework.transaction.annotation..")
            .because("application services may only use @Transactional from Spring");

    @ArchTest
    static final ArchRule adaptersDoNotCallEachOther = slices()
            .matching(BASE + ".adapter.(*).(*)..")
            .should().notDependOnEachOther();

    /** adapter.out.world is the HTTP client (anti-corruption layer) for world-service's airports (ADR 0008). */
    @ArchTest
    static final ArchRule httpTypesOnlyInWebAdapter = noClasses()
            .that().resideOutsideOfPackages(BASE + ".adapter.in.web..", BASE + ".adapter.out.world..",
                    BASE + ".config..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.http..", "org.springframework.web..", "jakarta.servlet..");

    @ArchTest
    static final ArchRule kafkaOnlyInMessagingAndConfig = noClasses()
            .that().resideOutsideOfPackages(BASE + ".adapter.in.messaging..", BASE + ".adapter.out.messaging..",
                    BASE + ".config..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework.kafka..")
            .orShould().dependOnClassesThat().resideInAPackage("org.apache.kafka..")
            .because("events go through the DomainEventPublisher port (outbox), never straight to Kafka");

    @ArchTest
    static final ArchRule jpaOnlyInPersistenceAdapter = noClasses()
            .that().resideOutsideOfPackage(BASE + ".adapter.out.persistence..")
            .should().dependOnClassesThat().resideInAnyPackage("jakarta.persistence..", "org.hibernate..",
                    "org.springframework.data..");

    @ArchTest
    static final ArchRule persistenceIsJpaOnly = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("java.sql..", "org.springframework.jdbc..")
            .because("persistence is JPA only: no JdbcTemplate or raw JDBC");

    @ArchTest
    static final ArchRule noLombok = noClasses()
            .should().dependOnClassesThat().resideInAPackage("lombok..");
}
