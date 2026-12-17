package com.omkar.durablejobs.webhook;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;

public record DeliveryResult(JobAttemptOutcome outcome, Integer httpStatus, String reasonCode) {
}
