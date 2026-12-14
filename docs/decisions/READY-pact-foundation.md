# READY: Pact foundation (round 9 Part 1)

The foundation is on `feature/pact-foundation`: merge this branch into yours, then write your pact tests
with `libs/contract-testing`. Details and the naming rules: [`contracts/README.md`](../../contracts/README.md);
decisions: [`agent-pact.md`](agent-pact.md); ADR 0033 follows on this branch.

## What exists

| Piece | Where |
|---|---|
| Test-only helper module | `libs/contract-testing` (pact-jvm 4.7.7: consumer `junit5`, provider `junit5`, `junit5spring`; `libs:outbox`) |
| Gradle | root `build.gradle.kts`: for every service except the gateway, task `pactConsumerTests` (deletes `contracts/pacts/<service>-*.json`, runs tag `pact-consumer` with `pact.rootDir`, `pact.writer.overwrite=false`); `test` excludes `pact-consumer`, runs `pact-provider`; `pact_do_not_track=true`; Kotlin 2.3.21 on test classpaths only. Root task `pactConsumerTests` runs all. |
| Per service | one line in `build.gradle.kts`: `testImplementation(project(":libs:contract-testing"))` (already added to all ten services; **a new service adds it** and is added to `serviceModules` in the root build, which makes it a pact module automatically) |
| Envelope serialization | `libs/outbox` `EventEnvelopes.toJson(...)`, used by `OutboxRelay` and by `WireEnvelopes` |
| Proof pair | `fleet-service` ← `research-service`, `contracts/pacts/fleet-service-research-service.json` |

## Helpers (package `com.airlinemanager.contracttesting`)

| Class | Use |
|---|---|
| `EnvelopePact` | consumer: `EnvelopePact.event(type, version).aggregate(aggregateType, keyExample).topic(topic).payload(dslBody).toPact(builder, description)`; checks the description is `"<type> v<n>[: variant]"`; `EXAMPLE_EVENT_ID` is the example `eventId` |
| `KafkaRecords` | consumer: `KafkaRecords.of(message)` → `ConsumerRecord<String,String>` (topic, key from metadata, value = example bytes); `of(topic, key, value)` |
| `PackagePrivate` | consumer: `construct(className, args...)` for package-private listeners/readers; `deliver(listener, record)` calls its `@KafkaListener` method; `call(target, name, args...)` for a listener with several methods |
| `ContractJson` | consumer: `bootObjectMapper()`, the mapper Spring Boot gives the listener |
| `WireEnvelopes` | provider: `WireEnvelopes.of("<service>", "<pkg>.adapter.out.messaging.OutboxDomainEventPublisher").message(domainEvent)` → `MessageAndMetadata` (exact record value, `topic`, `key`) |
| `PactDirs` | `PactDirs.FROM_SERVICE` for `@PactFolder` |

## Example: consumer message pact (copy from `services/fleet-service/.../contract/pact/ResearchEventsPactTest.java`)

```java
@Tag("pact-consumer")
@PactConsumerTest
@PactTestFor(providerName = "research-service", providerType = ProviderType.ASYNCH, pactVersion = PactSpecVersion.V4)
class ResearchEventsPactTest {

    final List<ResearchCompletedFact> facts = new ArrayList<>();
    final Object listener = PackagePrivate.construct(
            "com.airlinemanager.fleet.adapter.in.messaging.ResearchEventsListener",
            (UnlockModelsUseCase) fact -> { facts.add(fact); return new UnlockModelsUseCase.Outcome(false, 1, 0); },
            PackagePrivate.construct("com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader",
                    ContractJson.bootObjectMapper()));

    @Pact(consumer = "fleet-service")
    V4Pact aircraftUnlock(MessagePactBuilder builder) {
        return EnvelopePact.event("research.ResearchCompleted", 1)
                .aggregate("PlayerResearch", PLAYER)
                .topic("research.research.events.v1")
                .payload(new PactDslJsonBody()
                        .uuid("playerId", PLAYER)
                        .stringType("researchId", "AIR-MR-170")
                        .minArrayLike("effects", 1, new PactDslJsonBody()
                                .stringMatcher("kind", "AIRCRAFT_UNLOCK", "AIRCRAFT_UNLOCK")
                                .stringType("ref", "MR-170"), 1))
                .toPact(builder, "research.ResearchCompleted v1: aircraft unlock");
    }

    @Test
    @PactTestFor(pactMethod = "aircraftUnlock")
    void anAircraftUnlockUnlocksTheModel(V4Interaction.AsynchronousMessage message) {
        PackagePrivate.deliver(listener, KafkaRecords.of(message));
        assertThat(facts).singleElement().satisfies(f -> assertThat(f.unlockedModelRefs()).containsExactly("MR-170"));
    }
}
```

Nullable field the consumer reads: a second `@Pact` method `"<type> v1: <field> null"` with
`.nullValue("<field>")`. Exact enum-like values (kind, reason, currency, status): `stringMatcher(name, value, value)`
(a plain `stringValue` inside an array is only type-matched). Arrays: `minArrayLike(name, 1, element, 1)`.
Fixed examples only (no generators, no `now()`).

## Example: provider message verification (copy from `services/research-service/.../contract/pact/ResearchMessagePactProviderTest.java`)

```java
@Tag("pact-provider")
@Provider("research-service")
@PactFolder(PactDirs.FROM_SERVICE)
class ResearchMessagePactProviderTest {

    static final WireEnvelopes WIRE = WireEnvelopes.of("research-service",
            "com.airlinemanager.research.adapter.out.messaging.OutboxDomainEventPublisher");

    @BeforeEach
    void target(PactVerificationContext context) {
        context.setTarget(new MessageTestTarget());
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verify(PactVerificationContext context) {
        context.verifyInteraction();
    }

    @PactVerifyProvider("research.ResearchCompleted v1: aircraft unlock")
    MessageAndMetadata aircraftUnlock() {
        return WIRE.message(new ResearchCompleted(UUID.randomUUID(), AT, PLAYER, ResearchId.of("AIR-MR-170"),
                Track.AIRCRAFT, 1, AT, List.of(Effect.of(EffectKind.AIRCRAFT_UNLOCK, "MR-170", null))));
    }
}
```

A provider that already has a `*MessagePactProviderTest` (written by the Pact agent in Step 2) gets new
`@PactVerifyProvider` methods added to that class; a new provider (progression-service) creates its own.
Without any pact naming it, a provider test fails (no `@IgnoreNoPactsToVerify`): add it in the same commit
as the first consumer pact.

## Example: HTTP pacts

Consumer: `@PactTestFor(providerName = "world-service", pactVersion = PactSpecVersion.V4)` (default
provider type), `@Pact` method `V4Pact x(PactDslWithProvider builder)` ending with `.toPact(V4Pact.class)`,
test parameter `MockServer mockServer`, real adapter pointed at `mockServer.getUrl()`. Provider: `@WebMvcTest`
+ `PactVerificationInvocationContextProvider` (not `PactVerificationSpringProvider`, which the junit5spring
README rules out with `@WebMvcTest`) + `context.setTarget(new MockMvcTestTarget(mockMvc))`, `@State` methods
stubbing the `@MockBean` query ports, `@PactFilter(value = "Synchronous/HTTP", filter =
InteractionFilter.ByInteractionType.class)`. Written in Step 2 for world-service (see that class once it lands).

## Commands

```bash
./gradlew :services:<svc>:pactConsumerTests      # regenerate <svc>-*.json; commit the result
./gradlew :services:<svc>:test                   # provider verification included
./gradlew pactConsumerTests                      # all; CI then requires no change in contracts/pacts
```
