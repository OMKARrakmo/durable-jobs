package com.omkar.durablejobs.worker;

import java.time.Duration;
import java.time.Instant;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import org.springframework.stereotype.Component;

@Component
public class RetryPolicy {
    private final RetryProperties properties;

    public RetryPolicy(RetryProperties properties) {
        this.properties = properties;
    }

    /**
     * Decides the next job state using a one-based attempt number and the job's
     * total attempt budget. Retry due times are relative to the supplied finish time.
     */

    public Decision decide(JobAttemptOutcome outcome, int attemptNumber,
                           int maxAttempts, Instant finishedAt) {
        if (outcome == JobAttemptOutcome.ABANDONED) {
            throw new IllegalArgumentException("Abandonment requires decideAbandonment");
        }
        if (outcome == JobAttemptOutcome.SUCCEEDED) {
            return new Decision(JobStatus.SUCCEEDED, null);
        }

        if (outcome == JobAttemptOutcome.PERMANENT_FAILURE) {
            return new Decision(JobStatus.FAILED, null);
        }

        if (attemptNumber >= maxAttempts) {
            return new Decision(JobStatus.FAILED, null);
        }

        return new Decision(JobStatus.RETRY_WAIT, finishedAt.plus(backoffDelay(attemptNumber)));
    }

    /**
     * Decides RETRY_WAIT or FAILED for an abandoned execution.
     * attemptNumber is one-based and already consumed; maxAttempts is the saved job budget.
     * recoveryAt is PostgreSQL's batch timestamp. Terminal decisions have no due time.
     * Reuse backoffDelay for a retry; do not classify abandonment as an HTTP outcome.
     */
    public Decision decideAbandonment(int attemptNumber, int maxAttempts, Instant recoveryAt) {
        if (attemptNumber >= maxAttempts) {
            return new Decision(JobStatus.FAILED, null);
        }

        return new Decision(JobStatus.RETRY_WAIT, recoveryAt.plus(backoffDelay(attemptNumber)));
    }

    private Duration backoffDelay(int attemptNumber) {
        Duration delay = properties.initialDelay();
        Duration maxDelay = properties.maxDelay();
        for (int attempt = 1; attempt < attemptNumber && delay.compareTo(maxDelay) < 0; attempt++) {
            // 2* delay >= maxDelay  --> delay >=maxDelay-delay
            // delay >= maxDelay - delay means doubling would reach the cap, without risking overflow.
            if (delay.compareTo(maxDelay.minus(delay)) >= 0) {
                delay = maxDelay;
            } else {
                delay = delay.multipliedBy(2);
            }
        }

        return delay;
    }

    /** Terminal decisions have a null nextAttemptAt; RETRY_WAIT has a due time. */
    public record Decision(JobStatus status, Instant nextAttemptAt) {
    }
}
