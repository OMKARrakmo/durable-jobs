package com.omkar.durablejobs.job.entity;

public enum JobAttemptOutcome {
    SUCCEEDED,
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE
}
