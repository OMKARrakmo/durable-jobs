package com.omkar.durablejobs.webhook;

import com.omkar.durablejobs.job.entity.JobAttemptOutcome;

public record DeliveryResult(JobAttemptOutcome outcome, Integer httpStatus, String reasonCode) {
}
