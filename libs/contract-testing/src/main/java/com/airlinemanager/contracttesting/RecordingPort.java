package com.airlinemanager.contracttesting;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * A fake input port for consumer pact tests: records every call the listener makes and answers with a fixed
 * value. Works for any port interface, also those with several methods.
 *
 * <pre>{@code
 * RecordingPort<ProjectPlayerUseCase> port = RecordingPort.of(ProjectPlayerUseCase.class, ProjectionOutcome.APPLIED);
 * Object listener = PackagePrivate.construct(LISTENER, port.port(), reader);
 * PackagePrivate.deliver(listener, KafkaRecords.of(message));
 * PlayerCreatedFact fact = port.only("playerCreated", PlayerCreatedFact.class);
 * }</pre>
 */
public final class RecordingPort<T> {

    /** One call: the method name and its arguments. */
    public record Call(String method, List<Object> args) {
    }

    private final T port;
    private final List<Call> calls = new ArrayList<>();

    private RecordingPort(Class<T> type, Function<Method, Object> answer) {
        this.port = type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "equals" -> proxy == args[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            default -> "RecordingPort(" + type.getSimpleName() + ")";
                        };
                    }
                    calls.add(new Call(method.getName(), args == null ? List.of() : Arrays.asList(args)));
                    return answer.apply(method);
                }));
    }

    /**
     * A port whose methods return {@code answer} when their return type accepts it, else the first constant of
     * an enum return type, else {@code false}/{@code 0} for primitives, else {@code null}.
     */
    public static <T> RecordingPort<T> of(Class<T> type, Object answer) {
        return new RecordingPort<>(type, method -> defaultAnswer(method.getReturnType(), answer));
    }

    /** A port whose answers are computed per method. */
    public static <T> RecordingPort<T> answering(Class<T> type, Function<Method, Object> answer) {
        return new RecordingPort<>(type, answer);
    }

    public T port() {
        return port;
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** The first argument of the only call, which must be to {@code method}. */
    public <A> A only(String method, Class<A> argumentType) {
        if (calls.size() != 1 || !calls.get(0).method().equals(method)) {
            throw new AssertionError("Expected exactly one call to " + method + ", got " + calls);
        }
        return argumentType.cast(calls.get(0).args().get(0));
    }

    /** No call at all. */
    public void assertNoCall() {
        if (!calls.isEmpty()) {
            throw new AssertionError("Expected no call, got " + calls);
        }
    }

    private static Object defaultAnswer(Class<?> returnType, Object answer) {
        if (returnType == void.class) {
            return null;
        }
        if (answer != null && wrap(returnType).isInstance(answer)) {
            return answer;
        }
        if (returnType.isEnum()) {
            return returnType.getEnumConstants()[0];
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        return null;
    }

    private static Class<?> wrap(Class<?> type) {
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        return type;
    }
}
