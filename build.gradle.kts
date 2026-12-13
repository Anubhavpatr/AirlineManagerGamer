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
val libraryModules = listOf(project(":libs:domain-core"), project(":libs:outbox"), project(":libs:job-lease"))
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
    tasks.named<Test>("test") {
        useJUnitPlatform { excludeTags("integration") }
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

// outbox and job-lease are Spring Boot auto-configuration libraries: Boot BOM for versions, but no Boot plugin.
configure(listOf(project(":libs:outbox"), project(":libs:job-lease"))) {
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
