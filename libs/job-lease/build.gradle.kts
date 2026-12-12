// Job leases for @Scheduled work on several replicas (ADR 0019): one table, one native upsert,
// Spring Boot auto-configuration. Persistence is JPA only (native queries through EntityManager).
dependencies {
    api("org.springframework.boot:spring-boot-autoconfigure")
    api("org.springframework:spring-orm")
    api("org.springframework:spring-tx")
    api("org.springframework:spring-context")
    api("org.hibernate.orm:hibernate-core")
    implementation("org.slf4j:slf4j-api")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
