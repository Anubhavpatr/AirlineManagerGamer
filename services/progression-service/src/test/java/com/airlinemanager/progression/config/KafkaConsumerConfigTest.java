package com.airlinemanager.progression.config;

import com.airlinemanager.progression.adapter.in.messaging.UnprocessableEventException;
import com.fasterxml.jackson.core.JsonParseException;
import org.junit.jupiter.api.Test;
import org.springframework.classify.BinaryExceptionClassifier;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ExceptionClassifier;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

import java.lang.reflect.Method;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * ADR 0019: a lock or statement timeout in a listener's transaction is transient, so the error
 * handler retries it (5 attempts, exponential backoff, then the DLT); poison records are not retried.
 */
class KafkaConsumerConfigTest {

    @SuppressWarnings("unchecked")
    final CommonErrorHandler handler = new KafkaConsumerConfig().kafkaErrorHandler(mock(KafkaTemplate.class),
            "progression-service", Duration.ofSeconds(1), Duration.ofSeconds(30));

    @Test
    void lockAndStatementTimeoutsAreRetried() throws Exception {
        BinaryExceptionClassifier retryable = classifier();
        assertThat(retryable.classify(failed(new CannotAcquireLockException("lock timeout (55P03)")))).isTrue();
        assertThat(retryable.classify(failed(new QueryTimeoutException("statement timeout (57014)")))).isTrue();
    }

    @Test
    void poisonRecordsGoStraightToTheDeadLetterTopic() throws Exception {
        assertThat(classifier().classify(failed(new JsonParseException(null, "not json")))).isFalse();
        assertThat(classifier().classify(failed(new UnprocessableEventException("RouteOpened v2")))).isFalse();
    }

    private static ListenerExecutionFailedException failed(Throwable cause) {
        return new ListenerExecutionFailedException("listener failed", cause);
    }

    private BinaryExceptionClassifier classifier() throws Exception {
        Method getter = ExceptionClassifier.class.getDeclaredMethod("getClassifier");
        getter.setAccessible(true);
        return (BinaryExceptionClassifier) getter.invoke(handler);
    }
}
