// Test-only helpers for Pact consumer-driven contract tests (ADR 0033, round 9 brief Part 1 P-b).
// Services depend on it with testImplementation only; nothing here ever reaches a production jar.
val pactVersion = "4.7.7"

dependencies {
    api(project(":libs:outbox"))
    api("au.com.dius.pact.consumer:junit5:$pactVersion")
    api("au.com.dius.pact.provider:junit5:$pactVersion")
    api("au.com.dius.pact.provider:junit5spring:$pactVersion")
    api("org.junit.jupiter:junit-jupiter-api")
    api("org.apache.kafka:kafka-clients")
    api("org.springframework:spring-web")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
