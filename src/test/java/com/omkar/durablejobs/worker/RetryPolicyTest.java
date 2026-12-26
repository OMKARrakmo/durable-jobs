package com.omkar.durablejobs.worker;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Duration;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class RetryPolicyTest {

    @ParameterizedTest(name = "abandoned attempt {0}, saved budget {1}: retry after {2}s")
    @CsvSource({
            "1, 3, 5",
            "2, 3, 10",
            "4, 10, 40",
            "5, 10, 60",
            "6, 10, 60"
    })
    void abandonmentWithSavedBudgetRemainingShouldScheduleCappedBackoff(
            int attemptNumber, int savedMaxAttempts, long expectedDelaySeconds) {
        // A lower process setting must not override a previously saved job budget.
        RetryPolicy policy = new RetryPolicy(
                new RetryProperties(1, Duration.ofSeconds(5), Duration.ofSeconds(60)));
        Instant recoveryAt = Instant.parse("2026-12-25T12:00:00.123456Z");

        RetryPolicy.Decision decision = policy.decideAbandonment(
                attemptNumber, savedMaxAttempts, recoveryAt);

        assertEquals(JobStatus.RETRY_WAIT, decision.status());
        assertEquals(recoveryAt.plusSeconds(expectedDelaySeconds), decision.nextAttemptAt());
    }

    @ParameterizedTest(name = "abandoned attempt {0}, saved budget {1}: failed")
    @CsvSource({"3, 3", "1, 1", "4, 3"})
    void abandonmentWithSavedBudgetExhaustedShouldFailWithoutDueTime(
            int attemptNumber, int savedMaxAttempts) {
        // A higher process setting must not extend a previously saved job budget.
        RetryPolicy policy = new RetryPolicy(
                new RetryProperties(9, Duration.ofSeconds(5), Duration.ofSeconds(60)));
        Instant recoveryAt = Instant.parse("2026-12-25T12:00:00.123456Z");

        RetryPolicy.Decision decision = policy.decideAbandonment(
                attemptNumber, savedMaxAttempts, recoveryAt);

        assertEquals(JobStatus.FAILED, decision.status());
        assertNull(decision.nextAttemptAt());
    }

    @Test
    void successfulAttemptShouldMarkJobAsSucceeded() {

         RetryProperties properties = new RetryProperties(10, Duration.ofSeconds(5),Duration.ofSeconds(60));
         RetryPolicy retryPolicy = new RetryPolicy(properties);

         Instant finishedAt = Instant.parse("2026-12-22T12:00:00Z");

         RetryPolicy.Decision decision = retryPolicy.decide(
                 JobAttemptOutcome.SUCCEEDED,
                 1,
                 3,
                 finishedAt
         );

         assertEquals(JobStatus.SUCCEEDED, decision.status());
         assertNull(decision.nextAttemptAt());
    }

    @Test
    void failedAttemptShouldMarkJobAsFailed() {

        RetryProperties properties = new RetryProperties(10,Duration.ofSeconds(5),Duration.ofSeconds(60));
        RetryPolicy retryPolicy = new RetryPolicy(properties);

        Instant finishedAt = Instant.parse("2026-12-22T12:00:00Z");
        RetryPolicy.Decision decision = retryPolicy.decide(
                JobAttemptOutcome.PERMANENT_FAILURE,
                1,
                3,
                finishedAt
        );

        assertEquals(JobStatus.FAILED, decision.status());
        assertNull(decision.nextAttemptAt());

    }

    @Test
    void retryAttemptShouldMarkJobAsRetryWait() {
        RetryProperties properties = new RetryProperties(10,Duration.ofSeconds(5),Duration.ofSeconds(60));
        RetryPolicy retryPolicy = new RetryPolicy(properties);

        Instant finishedAt = Instant.parse("2026-12-22T12:00:00Z");
        RetryPolicy.Decision decision = retryPolicy.decide(
                JobAttemptOutcome.RETRYABLE_FAILURE,
                9,
                10,
                finishedAt
        );

        assertEquals(JobStatus.RETRY_WAIT, decision.status());
        assertEquals(finishedAt.plus(Duration.ofSeconds(60)), decision.nextAttemptAt());
    }

    @Test
    void retryAttemptShouldMarkJobAsRetryWaitWithExponentialBackoff() {
        RetryProperties properties = new RetryProperties(10,Duration.ofSeconds(5),Duration.ofSeconds(60));
        RetryPolicy retryPolicy = new RetryPolicy(properties);

        Instant finishedAt = Instant.parse("2026-12-22T12:00:00Z");
        RetryPolicy.Decision decision = retryPolicy.decide(
                JobAttemptOutcome.RETRYABLE_FAILURE,
                2,
                10,
                finishedAt
        );

        assertEquals(JobStatus.RETRY_WAIT, decision.status());
        assertEquals(finishedAt.plus(Duration.ofSeconds(10)), decision.nextAttemptAt());
    }

    @Test
    void  attemptNumberGreaterThanMaxAttemptsShouldMarkJobAsFailed() {
        RetryProperties properties = new RetryProperties(10,Duration.ofSeconds(5),Duration.ofSeconds(60));
        RetryPolicy retryPolicy = new RetryPolicy(properties);

        Instant finishedAt = Instant.parse("2026-12-22T12:00:00Z");
        RetryPolicy.Decision decision = retryPolicy.decide(
                JobAttemptOutcome.RETRYABLE_FAILURE,
                11,
                10,
                finishedAt
        );

        assertEquals(JobStatus.FAILED, decision.status());
        assertNull(decision.nextAttemptAt());
    }



}
