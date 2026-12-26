package com.omkar.durablejobs.job.service;

import java.util.UUID;
import com.omkar.durablejobs.job.dto.CreateJobRequest;
import com.omkar.durablejobs.job.dto.JobAttemptHistoryResponse;
import com.omkar.durablejobs.job.dto.JobResponse;

public interface JobService {
    JobResponse create(CreateJobRequest request);
    JobResponse getById(UUID id);
    JobAttemptHistoryResponse getAttempts(UUID id);
}
