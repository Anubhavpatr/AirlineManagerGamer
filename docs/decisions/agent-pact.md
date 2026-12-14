# Decision log: Pact agent (round 9 Part 1, branch `feature/pact-foundation`)

The project owner pre-approved every option marked "(Recommended)" and asked for no questions. The
contract is [`docs/next/round-9-brief.md`](../next/round-9-brief.md) Part 1 (P-a to P-g); the design
record is [ADR 0033](../adr/0033-pact-contract-testing.md). Each decision gives the question, what was
chosen and why.

## Step 0: the Pact facts, re-checked on 2026-12-14

Read: pact-jvm `consumer/junit5`, `provider/junit5`, `provider/junit5spring` READMEs, docs.pact.io
"system properties", Maven Central `maven-metadata.xml`, and the 4.7.7 jars themselves (`javap`).

| Brief says | Found | Effect |
|---|---|---|
| 4.7.7 is the latest on Maven Central | `<latest>4.7.7</latest>`, `<release>4.7.7</release>` | as briefed |
| default spec version V3, so `pactVersion = V4` always set | README: "default is V3" | as briefed |
| `MessagePactBuilder` + `toPact(V4Pact.class)`, parameter `V4Interaction.AsynchronousMessage` | both exist in 4.7.7 (`toPact(Class<P>)`, `withMetadata(Consumer<MetadataBuilder>)`); the README only shows the V3 message example and a `PactBuilder` V4 example | as briefed; works (proof pair green) |
| files to `build/pacts`, `pact.rootDir` changes it, merge by default, `pact.writer.overwrite=true` replaces | same | as briefed |
| `pact_do_not_track=true` | system property or env var | as briefed |
| `@PactFilter` + `InteractionFilter.ByInteractionType` | values `"Synchronous/HTTP"`, `"Asynchronous/Messages"` | used to split world-service |
| no pacts found → test fails unless `@IgnoreNoPactsToVerify` | same | as briefed |
| `@WebMvcTest` + `MockMvcTestTarget` (or `PactVerificationSpringProvider`) | **difference:** the junit5spring README says that with `@WebMvcTest` "you can't use `PactVerificationSpringProvider`" and must use `PactVerificationInvocationContextProvider` | world-service HTTP provider test uses `PactVerificationInvocationContextProvider` + `MockMvcTestTarget(mockMvc)`; recorded in ADR 0033 |

## Decisions

**D1. Kotlin version (the brief's "known risk").** `dependencyInsight` showed pact 4.7.7 requests
`kotlin-stdlib`/`kotlin-reflect` **2.3.21** and `kotlinx-coroutines` **1.11.0**, and the Spring Boot 3.3.4
BOM forces **1.9.25** / **1.8.1**; kotlin-reflect 1.9 cannot read Kotlin 2 metadata. Options: upgrade
Spring Boot (forbidden this round), override everywhere, **override on test classpaths only
(Recommended, chosen)**. A `resolutionStrategy.eachDependency` rule in the root build pins
`org.jetbrains.kotlin:*` to 2.3.21 and `kotlinx-coroutines-*` to 1.11.0 on configurations whose name starts
with `test` of every pact module and `libs:contract-testing`. Production `runtimeClasspath` has no Kotlin
at all (checked).

**D2. Where the Gradle wiring lives.** The brief allows "the root build and each service's build". Chosen:
the `pactConsumerTests` task, tag filters and system properties are defined **once** in the root
`build.gradle.kts` for every service except the gateway (no pact: it forwards bytes); each service's
`build.gradle.kts` gets only `testImplementation(project(":libs:contract-testing"))`. Why: one definition
cannot drift between 10 services. The task is never up to date (`outputs.upToDateWhen { false }`) so a
run always regenerates.

**D3. `occurredAt` matcher.** The brief suggests `timestamp`. A `datetime` format cannot express "fraction
optional", and Jackson writes `Instant` as `2026-12-14T10:00:00Z` or `...00.123456Z`. Chosen: a regex
matcher (`EnvelopePact.ISO_INSTANT_REGEX`) with a fixed example. Provider tests use instants with
microseconds to prove it.

**D4. Package-private listeners and publishers.** Listeners, `EnvelopeReader`s and
`OutboxDomainEventPublisher`s are package-private, but the brief puts pact tests in `<ctx>.contract.pact`.
Options: widen production visibility (outside this agent's ownership: main code), put the tests in the
adapter packages (breaks the frozen layout), **reflection helper `PackagePrivate` in
`libs/contract-testing` (Recommended, chosen)**: `construct(className, args...)` and `deliver(listener,
record)` (calls the one `@KafkaListener` method taking a `ConsumerRecord`; exceptions rethrown unchanged).
The input ports and facts are public, so everything the test asserts stays typed.

**D5. Provider mapping.** Every service's publisher has the constructor `OutboxDomainEventPublisher(OutboxWriter)`
(checked in all nine). `WireEnvelopes.of(producer, publisherClassName)` builds the real publisher with a
capturing `OutboxWriter` subclass, calls `publish(List.of(event))` through the public `DomainEventPublisher`
interface, and turns the captured `OutboxMessage` into the record value with `EventEnvelopes.toJson`, the
relay's own code path (brief P-b). Metadata: `topic`, `key` (= aggregateId, as the relay keys records) and
`contentType: application/json`.

**D6. `EventEnvelopes` signature.** Two overloads: `toJson(id, eventType, eventVersion, aggregateType,
aggregateId, occurredAt, payloadJson, producer, mapper)`, which `OutboxRelay.toRecord` calls with the row's
fields (byte for byte the old code: `readTree(payload)` then `writeValueAsString(envelope)`), and
`toJson(OutboxMessage, producer, mapper)` which serialises the payload as `OutboxWriter` stores it first.
`OutboxRelayTest` unchanged and green; `EventEnvelopesTest` pins the exact bytes.

**D7. Exact enum-like values inside arrays.** Matchers on an array cascade to its children, so a
`stringValue` inside `minArrayLike` is only type-matched. Where the consumer's behaviour depends on the
value (an effect `kind`, a `reason`, a `currency`), the pact uses a regex matcher equal to the value
(`stringMatcher("kind", "AIRCRAFT_UNLOCK", "AIRCRAFT_UNLOCK")`; pact regexes are full matches).

**D8. The consumer's ObjectMapper.** Listeners get Spring Boot's mapper in production;
`ContractJson.bootObjectMapper()` builds it the same way (`Jackson2ObjectMapperBuilder.json()`).

**D9. Envelope fields.** `eventType` and `eventVersion` exact (consumers route on them), `eventId` uuid,
`aggregateType`, `aggregateId` and `producer` by type (no consumer depends on their value).

**D10. Proof pair variants (research → fleet).** "aircraft unlock" (`AIR-MR-170`, `AIRCRAFT_UNLOCK` ref
`MR-170`), "no aircraft effect" (`GEN-TEAM-1`, `AUDIT_DISCOUNT_PERCENT` value 10), "unknown kind"
(`GEN-CARGO-1`, `CARGO_UNLOCKED`, a kind fleet does not know). Real catalogue ids from research's `V1`.
A negative check (provider sending `BANK_UNLOCK` for the aircraft interaction) fails verification.

## Progress and findings (Step 2, interrupted by the usage limit)

**Done (each its own commit, every pact file generated and committed, every provider verification green):**
auth→player; player→wallet, research, home-view; world→fleet, operations, banking, research, home-view
(messages); wallet events→network, fleet, operations, banking, research, home-view; money requests of network,
fleet, operations, research, banking→wallet (one interaction per command, reason and currency); network route/hub
events→fleet, operations, home-view; fleet aircraft events→operations, home-view; operations results→home-view;
research→fleet, operations, banking. Helpers added: `RecordingPort` (D11).

**D11. RecordingPort.** Input ports with several methods: a JDK proxy that records calls and answers with a fixed
value; `only(method, type)` returns the one argument.

**D12. Wallet commands in one `@Pact` method per provider.** The test receives
`List<V4Interaction.AsynchronousMessage>` and checks each; descriptions `"<command> v1: <reason> in <CURRENCY>"`.

**Differences between the P-c table and the code (for ADR 0033):**
- home-view does **not** handle `network.HubPurchaseCancelled` (`HubEventsListener.HANDLED` = `HubOpened` only): no interaction.
- home-view reads only `amount` of `operations.DailyResultUnpaid` v1; the event has no revenue/costs today, so the
  "[revenue and costs null]" variant is one plain interaction until the progression agent adds the fields (B1/B6).
- banking does not read `rejectionCode` of `wallet.WalletDebitRejected`; network and fleet do not handle `WalletCredited`.
- `fleet.AircraftAssigned` "a field missing" and `network.RouteOpened` "without market sizes" are consumer
  robustness cases (older events); the current provider always sends the fields, so the full event verifies them.
- `research.refund` in R$ is sent by two domain events with one payload shape: one interaction.
- operations reads the nullable `hubId` of `RouteOpened`: extra interaction "hubId null".
- No mismatch found: no `fix:` commit was needed.

**Completed after the interruption:** P-d.1 HTTP pacts (D13), the CI `contracts` job, ADR 0033,
ARCHITECTURE.md sections 10 and 13, the full build and the determinism check (see `DONE-pact.md`).

**D13. HTTP pacts.** `WorldHttpPactTest` in network, fleet and operations: the real adapter, built with
`RestClient.builder()` and the mock server URL, `GET /api/world/airports/{iata}` with states "airport DXB
exists" (200, only the fields each adapter reads), "airport ZZZ does not exist" (404 → empty) and "the world
data is busy" (503 → `AirportsUnavailableException`; 503 is what world really answers, from its
`PessimisticLockingFailureException` mapping). The adapters forward the caller's JWT, so the request has
`Authorization` matching `Bearer [A-Za-z0-9._-]+`; the consumer test signs in with a `JwtAuthenticationToken`.
`WorldHttpPactProviderTest`: `@WebMvcTest` with the real `SecurityConfig`, a mocked `JwtDecoder` (any token is
accepted, a missing one is still 401), `@MockBean` query ports stubbed in `@State` methods with
`WorldTestData.dxb()`, `MockMvcTestTarget`, `@PactFilter("Synchronous/HTTP")`.

**D14. CI job.** `contracts` needs `backend`, runs `./gradlew pactConsumerTests`, prints an `::error::` with the
changed files when `git status --porcelain -- contracts/pacts` is not empty, then `git diff --exit-code`.

**D15. ADR 0019.** No lock site, job or transaction was added: no ADR 0019 change.
