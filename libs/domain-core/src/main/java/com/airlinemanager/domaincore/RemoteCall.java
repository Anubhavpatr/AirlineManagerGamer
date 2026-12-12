package com.airlinemanager.domaincore;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an outbound port (or one of its methods) whose implementation leaves the process: an HTTP
 * call to another service, a message broker, anything remote. Such a call must never run inside a
 * database transaction (ADR 0019, rule R2): call it first, outside, then open a short transaction.
 *
 * <p>Enforced by each service's {@code NoRemoteCallInTransactionRulesTest} (an application service
 * with a {@code @Transactional} method may not depend on a {@code @RemoteCall} type) and at run time
 * by the adapters, which refuse to run while a transaction is active.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface RemoteCall {
}
