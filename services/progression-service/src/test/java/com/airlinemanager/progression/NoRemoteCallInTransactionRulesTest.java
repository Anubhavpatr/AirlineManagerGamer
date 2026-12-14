package com.airlinemanager.progression;

import com.airlinemanager.domaincore.RemoteCall;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Set;

import static com.tngtech.archunit.lang.conditions.ArchConditions.be;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

/**
 * ADR 0019: no network call inside a database transaction (R2), and coordination only through the
 * database (R1). The SQL-string and {@code synchronized}-block checks are in
 * {@code CoordinationSourceRulesTest} (ArchUnit does not see string constants or monitor blocks).
 */
@AnalyzeClasses(packages = "com.airlinemanager.progression", importOptions = ImportOption.DoNotIncludeTests.class)
class NoRemoteCallInTransactionRulesTest {

    static final String BASE = "com.airlinemanager.progression";
    static final String TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    static final String JTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    static final String KAFKA_LISTENER = "org.springframework.kafka.annotation.KafkaListener";
    static final String SCHEDULED = "org.springframework.scheduling.annotation.Scheduled";
    static final String JOB_LEASES = "com.airlinemanager.joblease.JobLeases";

    /** Clients that leave the process. */
    static final Set<String> NETWORK_CLIENTS = Set.of(
            "org.springframework.kafka.core.KafkaTemplate",
            "org.springframework.kafka.core.KafkaOperations",
            "org.springframework.web.client.RestClient",
            "org.springframework.web.client.RestTemplate",
            "org.springframework.web.reactive.function.client.WebClient");

    static final DescribedPredicate<JavaClass> HAVE_A_TRANSACTIONAL_METHOD =
            DescribedPredicate.describe("have a @Transactional method", c ->
                    c.isAnnotatedWith(TRANSACTIONAL) || c.isAnnotatedWith(JTA_TRANSACTIONAL)
                            || c.getMethods().stream().anyMatch(m ->
                            m.isAnnotatedWith(TRANSACTIONAL) || m.isAnnotatedWith(JTA_TRANSACTIONAL)));

    static final DescribedPredicate<JavaClass> REMOTE = DescribedPredicate.describe(
            "are @RemoteCall types or network clients (KafkaTemplate, RestClient, RestTemplate, WebClient)",
            NoRemoteCallInTransactionRulesTest::isRemote);

    static final DescribedPredicate<JavaClass> USE_A_NETWORK_CLIENT = DescribedPredicate.describe(
            "use a network client", c -> c.getDirectDependenciesFromSelf().stream()
                    .anyMatch(d -> NETWORK_CLIENTS.contains(d.getTargetClass().getName())));

    static final DescribedPredicate<JavaClass> HAVE_A_KAFKA_LISTENER = DescribedPredicate.describe(
            "have a @KafkaListener method", c -> c.isAnnotatedWith(KAFKA_LISTENER)
                    || c.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(KAFKA_LISTENER)));

    static final DescribedPredicate<JavaClass> ARE_SCHEDULED_JOBS = DescribedPredicate.describe(
            "have a @Scheduled method or are Runnable jobs in adapter.in.scheduling", c ->
                    c.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(SCHEDULED))
                            || c.getPackageName().startsWith(BASE + ".adapter.in.scheduling")
                            && c.isAssignableTo(Runnable.class) && !c.isInterface());

    static boolean isRemote(JavaClass c) {
        if (NETWORK_CLIENTS.contains(c.getName())) {
            return true;
        }
        if (c.isAnnotatedWith(RemoteCall.class) || c.getMethods().stream().anyMatch(m -> m.isAnnotatedWith(RemoteCall.class))) {
            return true;
        }
        return c.getAllRawInterfaces().stream().anyMatch(i -> i.isAnnotatedWith(RemoteCall.class));
    }

    // --- enforcement item 2: R2 ------------------------------------------------------------------

    @ArchTest
    static final ArchRule transactionalServicesMakeNoRemoteCalls = noClasses()
            .that().resideInAPackage(BASE + ".application.service..")
            .and(HAVE_A_TRANSACTIONAL_METHOD)
            .should().dependOnClassesThat(REMOTE)
            .because("no network call inside a database transaction: call remote ports first, outside, then open"
                    + " a short transaction (ADR 0019 R2)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule networkClientAdaptersAreNotTransactional = noClasses()
            .that(USE_A_NETWORK_CLIENT)
            .should(be(HAVE_A_TRANSACTIONAL_METHOD))
            .because("an adapter that wraps RestClient/WebClient/KafkaTemplate must not open a transaction"
                    + " (ADR 0019 R2)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule listenersMakeNoRemoteCalls = noClasses()
            .that(HAVE_A_KAFKA_LISTENER)
            .should().dependOnClassesThat(REMOTE)
            .because("a @KafkaListener hands over to the application service (the transaction boundary) and"
                    + " calls no remote service itself (ADR 0019 R2)")
            .allowEmptyShould(true);

    // --- enforcement item 4: R1 ------------------------------------------------------------------

    @ArchTest
    static final ArchRule noJavaLocks = noClasses()
            .should().dependOnClassesThat().resideInAPackage("java.util.concurrent.locks..")
            .because("coordination lives in the database, not in one JVM (ADR 0019 R1)");

    @ArchTest
    static final ArchRule noOptimisticVersion = noFields()
            .should().beAnnotatedWith("jakarta.persistence.Version")
            .orShould().beAnnotatedWith("javax.persistence.Version")
            .because("locking is pessimistic: no @Version (ADR 0001, ADR 0019 R1)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule noSynchronizedMethods = noMethods()
            .that().areDeclaredInClassesThat().resideInAPackage(BASE + "..")
            .should().haveModifier(JavaModifier.SYNCHRONIZED)
            .because("synchronized coordinates one JVM only; use the database (ADR 0019 R1)")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule scheduledWorkTakesALease = classes()
            .that(ARE_SCHEDULED_JOBS)
            .should().dependOnClassesThat().haveFullyQualifiedName(JOB_LEASES)
            .because("a scheduled job takes a job lease first, then claims rows with SKIP LOCKED (ADR 0019)")
            .allowEmptyShould(true);
}
