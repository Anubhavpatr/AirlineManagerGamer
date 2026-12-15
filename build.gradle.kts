import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("org.springframework.boot") version "3.3.4" apply false
    id("io.spring.dependency-management") version "1.1.6" apply false
    java
}

allprojects {
    group = "com.ibm.consulting"
    version = "0.1.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

// Versions not (or not recently enough) managed by the Spring Boot BOM.
// Testcontainers >= 1.21.4 is required for Docker Engine 29+ (minimum API version 1.44).
val testcontainersVersion = "1.21.4"
val archunitVersion = "1.3.0"

// Only configure leaf modules that have a build.gradle.kts, not the intermediate ":services"
// and ":libs" nodes Gradle creates implicitly from nested include() paths: those have no source
// and no main class, so applying the Boot plugin to them makes ":services:bootJar" fail.
val libraryModules = listOf(
    project(":libs:domain-core"),
    project(":libs:outbox"),
    project(":libs:job-lease"),
    project(":libs:contract-testing"),
)
val serviceModules = listOf(
    project(":services:gateway-service"),
    project(":services:auth-service"),
    project(":services:player-service"),
    project(":services:wallet-service"),
    project(":services:home-view-service"),
    project(":services:world-service"),
    project(":services:network-service"),
    project(":services:fleet-service"),
    project(":services:operations-service"),
    project(":services:research-service"),
    project(":services:banking-service"),
    project(":services:progression-service"),
    project(":services:staff-service"),
    project(":services:cargo-service"),
)

configure(libraryModules + serviceModules) {
    apply(plugin = "java")

    java {
        toolchain {
            languageVersion = JavaLanguageVersion.of(21)
        }
    }

    tasks.withType<JavaCompile> {
        options.compilerArgs.add("-parameters")
    }

    // Unit, web-slice and ArchUnit tests run in `build`. Tests tagged "integration" need Docker
    // (Testcontainers) and run with `./gradlew integrationTest`.
    // Pact (ADR 0033): consumer tests (tag "pact-consumer") write contracts/pacts and run only in
    // `pactConsumerTests`; provider tests (tag "pact-provider") only read it and run in `test`.
    tasks.named<Test>("test") {
        useJUnitPlatform { excludeTags("integration", "pact-consumer") }
    }

    tasks.withType<Test>().configureEach {
        systemProperty("pact_do_not_track", "true")
    }

    val sourceSets = the<SourceSetContainer>()
    tasks.register<Test>("integrationTest") {
        description = "Runs Testcontainers-based adapter integration tests (requires Docker)."
        group = "verification"
        testClassesDirs = sourceSets["test"].output.classesDirs
        classpath = sourceSets["test"].runtimeClasspath
        useJUnitPlatform { includeTags("integration") }
        shouldRunAfter("test")
    }
}

// domain-core is pure Java: no Spring BOM, no Spring dependencies.
project(":libs:domain-core") {
    apply(plugin = "java-library")
}

// outbox and job-lease are Spring Boot auto-configuration libraries, contract-testing is the test-only
// Pact helper library (ADR 0033): Boot BOM for versions, but no Boot plugin.
configure(listOf(project(":libs:outbox"), project(":libs:job-lease"), project(":libs:contract-testing"))) {
    apply(plugin = "java-library")
    apply(plugin = "io.spring.dependency-management")
    the<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension>().apply {
        imports {
            mavenBom(SpringBootPlugin.BOM_COORDINATES)
            mavenBom("org.testcontainers:testcontainers-bom:$testcontainersVersion")
        }
    }
}

configure(serviceModules) {
    apply(plugin = "org.springframework.boot")
    apply(plugin = "io.spring.dependency-management")
    the<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension>().apply {
        imports {
            mavenBom("org.testcontainers:testcontainers-bom:$testcontainersVersion")
        }
        dependencies {
            dependency("com.tngtech.archunit:archunit-junit5:$archunitVersion")
        }
    }
}

// Pact consumer-driven contracts (ADR 0033, round 9 brief Part 1 P-a). Every service but the gateway
// takes part (the gateway forwards bytes and has no pact). `pactConsumerTests` of a service deletes its
// own contracts/pacts/<service>-*.json, then runs its tests tagged "pact-consumer", which write the
// files again (merging the interactions of several test classes), so a removed interaction disappears.
// CI runs it and fails when contracts/pacts changed (job `contracts`).
val pactDirectory = rootProject.file("contracts/pacts")
val pactModules = serviceModules.filter { it.name != "gateway-service" }

// pact-jvm 4.7.7 is Kotlin 2.3 code; the Spring Boot 3.3.4 BOM pins Kotlin 1.9.25, whose kotlin-reflect
// cannot read Kotlin 2 metadata. Override the Kotlin (and kotlinx-coroutines) version on the test classpaths only (ADR 0033): no
// production configuration of any service changes, and Spring Boot is not upgraded.
val pactKotlinVersion = "2.3.21"
val pactCoroutinesVersion = "1.11.0"
configure(pactModules + project(":libs:contract-testing")) {
    configurations.matching { it.name.startsWith("test") }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") {
                useVersion(pactKotlinVersion)
                because("pact-jvm 4.7.7 needs Kotlin 2.3 (ADR 0033); test classpaths only")
            }
            if (requested.group == "org.jetbrains.kotlinx" && requested.name.startsWith("kotlinx-coroutines")) {
                useVersion(pactCoroutinesVersion)
                because("pact-jvm 4.7.7 requests kotlinx-coroutines 1.11 (ADR 0033); test classpaths only")
            }
        }
    }
}

configure(pactModules) {
    val sourceSets = the<SourceSetContainer>()
    val consumerName = name
    val pactDir = pactDirectory
    tasks.register<Test>("pactConsumerTests") {
        description = "Regenerates this service's consumer pacts in contracts/pacts (Pact, ADR 0033)."
        group = "verification"
        testClassesDirs = sourceSets["test"].output.classesDirs
        classpath = sourceSets["test"].runtimeClasspath
        useJUnitPlatform { includeTags("pact-consumer") }
        systemProperty("pact.rootDir", pactDir.absolutePath)
        systemProperty("pact.writer.overwrite", "false")
        filter.isFailOnNoMatchingTests = false
        outputs.upToDateWhen { false }
        doFirst {
            pactDir.mkdirs()
            pactDir.listFiles { file -> file.name.startsWith("$consumerName-") && file.name.endsWith(".json") }
                ?.forEach { it.delete() }
        }
    }
}

tasks.register("pactConsumerTests") {
    description = "Regenerates every consumer pact in contracts/pacts (Pact, ADR 0033)."
    group = "verification"
    dependsOn(pactModules.map { "${it.path}:pactConsumerTests" })
}
