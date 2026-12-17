package com.omkar.durablejobs.job.service;

import java.util.Optional;
import java.util.UUID;

import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.common.enums.JobStatus;
import com.omkar.durablejobs.job.repository.JobRepository;
import com.omkar.durablejobs.job.repository.JobRepository.QueuedJobView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JobExecutionService {
    private final JobRepository repository;

    @Transactional
    public Optional<ClaimedJob> claimNext() {
        Optional<QueuedJobView> result =
                repository.findFirstByStatusOrderByCreatedAtAscIdAsc(JobStatus.QUEUED);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        QueuedJobView candidate = result.get();

        ClaimedJob claimedJob = new ClaimedJob(
                candidate.getId(),
                candidate.getPayload()
        );

        int updatedRows = repository.claimIfQueued(claimedJob.id());
        if (updatedRows == 1) {
            return Optional.of(claimedJob);
        }

        return Optional.empty();
    }

    @Transactional
    public boolean complete(UUID id, JobStatus outcome) {
        if (id == null) {
            throw new NullPointerException("Job ID is required");
        }

        if (outcome != JobStatus.SUCCEEDED && outcome != JobStatus.FAILED) {
            throw new IllegalArgumentException("Outcome must be SUCCEEDED or FAILED");
        }
        return repository.completeIfRunning(id, outcome) == 1;
    }
}
