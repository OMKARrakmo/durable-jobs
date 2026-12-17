package com.omkar.durablejobs.job.dto;

import java.time.Instant;
import java.util.UUID;
import com.omkar.durablejobs.common.enums.JobStatus;
import tools.jackson.databind.JsonNode;

public record JobResponse(UUID id, JobStatus status, JsonNode payload, Instant createdAt) {
}
