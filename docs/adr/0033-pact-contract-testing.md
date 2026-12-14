# ADR 0033: Consumer-driven contract tests with Pact

- Status: accepted
- Date: 2026-12-14
- Builds on: [ADR 0018](0018-outbox-relay-mini-transactions.md) (outbox relay, the record value), ARCHITECTURE.md
  sections 7 (published language) and 10 (testing).
- Contract: `docs/next/round-9-brief.md` Part 1 (P-a to P-g, frozen).
- Decision log: `docs/decisions/agent-pact.md`.

## Context

Every round broke at least one producer/consumer pair that compiled and passed its own tests (round 7:
Home's revenue and costs on an unpaid day; round 8: the loan schema guessed three field names). The
integrator compared records by hand. Producers and consumers own separate copies of every payload record
(services never import each other's classes), so nothing but a test across the boundary can catch drift.

## Decision

**Consumer-driven contracts with [Pact](https://pact.io)** (pact-jvm **4.7.7**, specification **V4**) for
every consumed event and every service-to-service HTTP call; the files are **committed**, no broker yet.

1. **Layout.** `contracts/pacts/<consumer>-<provider>.json`, participant names = Gradle project names; one
   file per pair, holding message and HTTP interactions. `contracts/README.md` describes the rules.
2. **Shared test module `libs/contract-testing`** (test scope only): `EnvelopePact` (our envelope: `eventId`
   uuid, `eventType` and `eventVersion` exact, `aggregateType`, `aggregateId`, `producer` by type,
   `occurredAt` ISO-instant regex; metadata `topic` exact, `key` by type), `KafkaRecords` (pact message →
   `ConsumerRecord`), `WireEnvelopes` (domain event → real publisher → exact record value), `RecordingPort`
   (recording fake for any input port), `PackagePrivate` (reaches the package-private listeners, readers and
   publishers; production visibility is unchanged), `ContractJson` (Spring Boot's mapper), `PactDirs`.
3. **One serialization path.** `libs/outbox` `EventEnvelopes.toJson` builds the Kafka record value; the
   `OutboxRelay` and the provider tests both call it (the relay's bytes are unchanged).
4. **Consumer tests** (tag `pact-consumer`) feed each example to the **real listener** (or, for HTTP, the
   real `RestClient` adapter against the Pact mock server) and assert what it builds. They only name the
   fields the consumer reads; one interaction per variant and per nullable field the consumer reads;
   descriptions `"<eventType> v<n>[: <variant>]"`; fixed examples only (byte-identical regeneration).
5. **Provider tests** (tag `pact-provider`, in `./gradlew build`): each message description is produced from
   the **real domain event** through the service's real `OutboxDomainEventPublisher` and `EventEnvelopes`;
   HTTP interactions run in a `@WebMvcTest` with `MockMvcTestTarget`, `@State` stubs of the query ports and
   the real security (mocked `JwtDecoder`). world-service splits message and HTTP interactions with
   `@PactFilter(InteractionFilter.ByInteractionType)`. A provider test fails if no pact names it.
6. **Gradle** (root build, every service but the gateway): `test` excludes `pact-consumer`; task
   `pactConsumerTests` deletes `contracts/pacts/<service>-*.json`, then runs the consumer tests with
   `pact.rootDir=contracts/pacts`, `pact.writer.overwrite=false` (several classes merge into one file) and
   is never up to date; `pact_do_not_track=true` on every test JVM; root `pactConsumerTests` runs all.
   `contracts/.gitattributes` keeps pact files LF (pact-jvm writes the OS line separator in places).
7. **CI** job `contracts` (needs `backend`): `./gradlew pactConsumerTests`, then `git status --porcelain`
   and `git diff --exit-code` on `contracts/pacts` must show nothing.
8. **Rule** (ARCHITECTURE.md section 13): every new or changed event or service-to-service HTTP endpoint
   ships with its consumer pact and provider verification in the same round and branch.

## Facts we rely on, with sources (checked 2026-12-14)

| Fact | Source |
|---|---|
| 4.7.7 is the latest release of `au.com.dius.pact.consumer:junit5` | `repo1.maven.org/.../consumer/junit5/maven-metadata.xml` (`<latest>`, `<release>`) |
| The JUnit 5 consumer default spec is V3: set `pactVersion = PactSpecVersion.V4` | pact-jvm `consumer/junit5/README.md` |
| `MessagePactBuilder.toPact(V4Pact.class)`, `withMetadata(Consumer<MetadataBuilder>)`, test parameter `V4Interaction.AsynchronousMessage` (or a `List` of them) | the 4.7.7 jars (`javap`), proven by the committed tests |
| Files go to `build/pacts` unless `pact.rootDir`; an existing file is merged unless `pact.writer.overwrite=true` | consumer README; docs.pact.io "JVM system properties" |
| `pact_do_not_track=true` disables the analytics call | consumer and provider READMEs; docs.pact.io system properties |
| `@Provider`, `@PactFolder`, `@TestTemplate` + `PactVerificationInvocationContextProvider`, `MessageTestTarget`, `@PactVerifyProvider` returning content or `MessageAndMetadata`, `@State`, `@PactFilter` with `"Synchronous/HTTP"` / `"Asynchronous/Messages"` | pact-jvm `provider/junit5/README.md` |
| With no pact to verify the test fails unless `@IgnoreNoPactsToVerify` | provider junit5 README |
| With `@WebMvcTest` use `PactVerificationInvocationContextProvider` (not `PactVerificationSpringProvider`) and `MockMvcTestTarget(mockMvc)` | pact-jvm `provider/junit5spring/README.md` ("Important" note) — **differs from the brief**, which allowed either |
| Pact has no "optional / or null" matcher; arrays need a minimum of 1 or an explicit empty array | docs.pact.io (matching, "optional attributes" FAQ), as read for the brief |
| `can-i-deploy`, verification results and pending/WIP pacts need a Pact Broker | docs.pact.io (sharing pacts, broker) |

## The Kotlin finding

pact-jvm 4.7.7 is Kotlin 2.3 code and requests `kotlin-stdlib`/`kotlin-reflect` **2.3.21** and
`kotlinx-coroutines` **1.11.0**; the Spring Boot **3.3.4** BOM pins **1.9.25** and **1.8.1**, and Kotlin 1.9's
reflection cannot read Kotlin 2 metadata. We do not upgrade Spring Boot this round. The root build pins
`org.jetbrains.kotlin:*` to 2.3.21 and `kotlinx-coroutines-*` to 1.11.0 **on configurations whose name starts
with `test`** of the pact modules and `libs:contract-testing` only. No production `runtimeClasspath` contains
Kotlin (checked with `dependencies`). Remove the override when Spring Boot's BOM reaches Kotlin 2.3.

## Differences between the brief's P-c table and the code (no listener behaviour changed)

- home-view does not handle `network.HubPurchaseCancelled` (`HubEventsListener` handles `HubOpened` only): no
  interaction.
- home-view reads only `amount` of `operations.DailyResultUnpaid` v1; the event carries no revenue or costs
  before round 9, so "[revenue and costs null]" is a plain interaction. The progression agent adds the new
  fields and their interactions (brief B1, B6).
- Wallet answers: network and fleet handle `WalletDebited`/`WalletDebitRejected` only; banking does not read
  `rejectionCode`.
- operations reads the nullable `hubId` of `network.RouteOpened`: an extra interaction "hubId null".
- `fleet.AircraftAssigned` "a field missing" and `network.RouteOpened` "without market sizes" are consumer
  robustness cases for older events; the current provider always sends the fields, and since a provider may
  send more, the full event verifies them.
- `research.refund` in R$ is sent by `ResearchRefundRequested` and `LabRefundRequested` with one payload shape:
  one interaction.
- Wallet commands: description `"<command> v1: <reason> in <CURRENCY>"`, reason and currency exact (wallet's
  cash-flow categories depend on the reason).
- HTTP: the 5xx world really sends for an airport lookup is **503** (`PessimisticLockingFailureException`,
  ADR 0019 busy mapping); the request carries the caller's forwarded bearer token.
- No pact revealed a real mismatch; no production fix was needed.

## Consequences

- Drift between two services fails CI: a provider that removes or renames a field fails its own build; a
  consumer that reads a new field must regenerate and commit its pact.
- The existing hand-written contract tests stay (brief P-f); from round 10 one may be removed only in a commit
  that names the pact interactions replacing every variant it covers.
- Reflection (`PackagePrivate`) ties the pact tests to class names of adapters; a rename shows up as a test
  failure, not silently.

## Later (not in round 9)

- A **Pact Broker** (OSS, in compose) or PactFlow: versioned pacts, published verification results,
  `can-i-deploy` before a deploy, pending and WIP pacts. The next step once services are deployed separately.
- **Frontend as consumer `web`** (round 10): pact-js `@pact-foundation/pact` V4 (`PactV4`, `dir` =
  `contracts/pacts`), verified in each service's web slice.
- Remove the Kotlin override after a Spring Boot upgrade.
