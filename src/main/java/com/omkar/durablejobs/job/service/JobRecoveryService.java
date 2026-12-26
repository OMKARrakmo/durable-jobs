package com.omkar.durablejobs.job.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.job.entity.JobAttempt;
import com.omkar.durablejobs.job.repository.JobAttemptRepository;
import com.omkar.durablejobs.job.repository.JobRepository;
import com.omkar.durablejobs.worker.RecoveryProperties;
import com.omkar.durablejobs.worker.RetryPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JobRecoveryService {
    private final JobRepository repository;
    private final JobAttemptRepository attemptRepository;
    private final RecoveryProperties properties;
    private final RetryPolicy retryPolicy;

    @Transactional
    public int recoverBatch() {
        Instant recoveryAt = repository.recoveryTimestamp();
        // Materialize every selected job lock before reading any attempt rows.
        List<UUID> jobIds = repository.findExpiredJobsForUpdate(recoveryAt, properties.batchSize())
                .stream().map(JobRepository.RecoveryCandidateView::getId).toList();

        for (UUID jobId : jobIds) {
            // Previous bulk updates clear JPA's context, but retain all database locks.
            Job job = repository.findById(jobId).orElseThrow();
            if (job.getStatus() != JobStatus.RUNNING || job.getCurrentAttemptId() == null
                    || job.getLeaseExpiresAt() == null || job.getLeaseExpiresAt().isAfter(recoveryAt)) {
                throw new IllegalStateException("Locked recovery job is not eligible");
            }
            if (job.getMaxAttempts() == null || job.getMaxAttempts() < 1) {
                throw new IllegalStateException("Recovery job has no saved attempt budget");
            }

            UUID attemptId = job.getCurrentAttemptId();
            JobAttempt attempt = attemptRepository.findOpenAttempt(attemptId, jobId)
                    .orElseThrow(() -> new IllegalStateException("Recovery owner has no open attempt"));
            int attemptNumber = attempt.getAttemptNumber();
            RetryPolicy.Decision decision = retryPolicy.decideAbandonment(
                    attemptNumber, job.getMaxAttempts(), recoveryAt);
            Instant nextAttemptAt = decision.nextAttemptAt() == null
                    ? null : decision.nextAttemptAt().truncatedTo(ChronoUnit.MICROS);

            int finishedAttempts = attemptRepository.completeIfOpen(
                    attemptId, jobId, attemptNumber, recoveryAt,
                    JobAttemptOutcome.ABANDONED, null, "LEASE_EXPIRED");
            if (finishedAttempts != 1) {
                throw new IllegalStateException("Recovery open attempt was not updated");
            }

            int recoveredJobs = repository.completeIfRunning(
                    jobId, attemptId, decision.status(), nextAttemptAt);
            if (recoveredJobs != 1) {
                throw new IllegalStateException("Recovery owned job was not updated");
            }
        }
        return jobIds.size();
    }
}
