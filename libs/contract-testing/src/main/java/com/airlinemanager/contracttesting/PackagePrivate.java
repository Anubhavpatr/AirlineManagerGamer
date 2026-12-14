package com.airlinemanager.contracttesting;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Reflection for pact tests (ADR 0033). Listeners, envelope readers and outbox publishers are package-private
 * adapter classes; pact tests live in {@code <ctx>.contract.pact} (round 9 brief P-c), so they reach them
 * here instead of widening production visibility. Everything else in a pact test is ordinary typed code.
 */
public final class PackagePrivate {

    private PackagePrivate() {
    }

    /** A new instance of {@code className} through its constructor that accepts {@code args} (in order). */
    public static Object construct(String className, Object... args) {
        return construct(Object.class, className, args);
    }

    /** A new instance of {@code className}, as {@code type}. */
    public static <T> T construct(Class<T> type, String className, Object... args) {
        Class<?> clazz = load(className);
        List<Constructor<?>> matching = Arrays.stream(clazz.getDeclaredConstructors())
                .filter(c -> accepts(c.getParameterTypes(), args))
                .toList();
        if (matching.size() != 1) {
            throw new IllegalArgumentException(className + ": " + matching.size()
                    + " constructors accept " + Arrays.toString(args));
        }
        try {
            Constructor<?> constructor = matching.get(0);
            constructor.setAccessible(true);
            return type.cast(constructor.newInstance(args));
        } catch (InvocationTargetException e) {
            throw rethrow(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot construct " + className, e);
        }
    }

    /** Calls the (possibly package-private) instance method {@code name} that accepts {@code args}. */
    public static Object call(Object target, String name, Object... args) {
        List<Method> matching = Arrays.stream(target.getClass().getDeclaredMethods())
                .filter(m -> m.getName().equals(name) && accepts(m.getParameterTypes(), args))
                .toList();
        if (matching.size() != 1) {
            throw new IllegalArgumentException(target.getClass().getName() + "." + name + ": "
                    + matching.size() + " methods accept " + Arrays.toString(args));
        }
        return invoke(matching.get(0), target, args);
    }

    /**
     * Delivers a record to the listener's {@code @KafkaListener} method (the only one taking a
     * {@code ConsumerRecord}); exceptions the listener throws are rethrown unchanged.
     */
    public static void deliver(Object listener, Object consumerRecord) {
        List<Method> listeners = Arrays.stream(listener.getClass().getDeclaredMethods())
                .filter(m -> Arrays.stream(m.getAnnotations())
                        .anyMatch(a -> a.annotationType().getName()
                                .equals("org.springframework.kafka.annotation.KafkaListener")))
                .filter(m -> m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(consumerRecord))
                .toList();
        if (listeners.size() != 1) {
            throw new IllegalArgumentException(listener.getClass().getName() + " has " + listeners.size()
                    + " @KafkaListener methods taking a ConsumerRecord; use call(..) with the method name");
        }
        invoke(listeners.get(0), listener, consumerRecord);
    }

    private static Object invoke(Method method, Object target, Object... args) {
        try {
            method.setAccessible(true);
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw rethrow(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot call " + method, e);
        }
    }

    private static Class<?> load(String className) {
        try {
            return Class.forName(className, true, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("No class " + className, e);
        }
    }

    private static boolean accepts(Class<?>[] parameters, Object[] args) {
        if (parameters.length != args.length) {
            return false;
        }
        for (int i = 0; i < parameters.length; i++) {
            if (args[i] != null && !wrap(parameters[i]).isInstance(args[i])) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> wrap(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        return switch (type.getName()) {
            case "int" -> Integer.class;
            case "long" -> Long.class;
            case "boolean" -> Boolean.class;
            case "double" -> Double.class;
            default -> type;
        };
    }

    /** Rethrows checked exceptions too, so a test sees what the production code threw. */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException rethrow(Throwable e) throws E {
        throw (E) e;
    }
}
