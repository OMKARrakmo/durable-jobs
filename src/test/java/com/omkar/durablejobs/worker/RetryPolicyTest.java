package com.omkar.durablejobs.worker;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class RetryPolicyTest {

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
