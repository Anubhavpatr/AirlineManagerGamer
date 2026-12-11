// Infrastructure only: outbox writer + relay, inbox (processed_event), Spring Boot auto-configuration.
// Persistence is JPA only (no JdbcTemplate / java.sql). Never put a bounded context's domain types here.
dependencies {
    api(project(":libs:domain-core"))
    api("org.springframework.boot:spring-boot-autoconfigure")
    api("org.springframework:spring-orm")
    api("org.springframework:spring-tx")
    api("org.hibernate.orm:hibernate-core")
    api("org.springframework.kafka:spring-kafka")
    api("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("org.slf4j:slf4j-api")

    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.testcontainers:kafka")
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
