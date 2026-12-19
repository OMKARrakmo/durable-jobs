package com.omkar.durablejobs.job.dto;

import java.util.UUID;

public record ClaimedJob(UUID id, String payload, UUID attemptId, int attemptNumber, int maxAttempts) {
}
