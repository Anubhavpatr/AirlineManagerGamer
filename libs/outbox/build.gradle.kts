// Infrastructure only: outbox writer + relay, inbox (processed_event), Spring Boot auto-configuration.
// Never put a bounded context's domain types here.
dependencies {
    api(project(":libs:domain-core"))
    api("org.springframework.boot:spring-boot-autoconfigure")
    api("org.springframework:spring-jdbc")
    api("org.springframework:spring-tx")
    api("org.springframework.kafka:spring-kafka")
    api("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    implementation("org.slf4j:slf4j-api")

    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-jdbc")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.testcontainers:kafka")
    testRuntimeOnly("org.postgresql:postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
