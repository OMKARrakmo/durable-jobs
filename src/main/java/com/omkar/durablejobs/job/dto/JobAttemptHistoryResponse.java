package com.omkar.durablejobs.job.dto;

import java.util.List;
import java.util.UUID;
import com.omkar.durablejobs.common.enums.JobStatus;

public record JobAttemptHistoryResponse(UUID jobId, JobStatus status, Integer maxAttempts,
                                        List<JobAttemptResponse> attempts) {
}
