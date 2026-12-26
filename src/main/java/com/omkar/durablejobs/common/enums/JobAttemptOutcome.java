package com.omkar.durablejobs.common.enums;

public enum JobAttemptOutcome {
    SUCCEEDED,
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE,
    ABANDONED
}
