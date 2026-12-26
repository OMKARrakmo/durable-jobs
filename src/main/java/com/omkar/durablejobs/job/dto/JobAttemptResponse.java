package com.omkar.durablejobs.job.dto;

import java.time.Instant;
import java.util.UUID;
import com.omkar.durablejobs.common.enums.JobAttemptOutcome;

public record JobAttemptResponse(UUID id, int attemptNumber, Instant claimedAt,
                                 Instant finishedAt, JobAttemptOutcome outcome,
                                 Integer httpStatus, String reasonCode) {
}
