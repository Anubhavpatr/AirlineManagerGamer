package com.airlinemanager.contracttesting;

/**
 * Where the pact files live (round 9 brief P-a): {@code contracts/pacts/<consumer>-<provider>.json} at the
 * repository root, committed. Consumer tests write there through the system property {@code pact.rootDir}
 * that the Gradle task {@code pactConsumerTests} sets; provider tests read it with
 * {@code @PactFolder(PactDirs.FROM_SERVICE)} (Gradle runs tests in the module directory).
 */
public final class PactDirs {

    /** The pact folder relative to a service module ({@code services/<service>}), for {@code @PactFolder}. */
    public static final String FROM_SERVICE = "../../contracts/pacts";

    /** The system property pact-jvm writes pact files under. */
    public static final String ROOT_DIR_PROPERTY = "pact.rootDir";

    /** JUnit tag of consumer pact tests: excluded from {@code test}, run by {@code pactConsumerTests}. */
    public static final String CONSUMER_TAG = "pact-consumer";

    /** JUnit tag of provider verification tests: run in {@code test}. */
    public static final String PROVIDER_TAG = "pact-provider";

    private PactDirs() {
    }
}
