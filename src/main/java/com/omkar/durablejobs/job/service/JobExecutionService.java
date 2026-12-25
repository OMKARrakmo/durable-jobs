package com.omkar.durablejobs.job.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.job.entity.JobAttempt;
import com.omkar.durablejobs.job.repository.JobAttemptRepository;
import com.omkar.durablejobs.job.repository.JobRepository;
import com.omkar.durablejobs.job.repository.JobRepository.ClaimCandidateView;
import com.omkar.durablejobs.webhook.DeliveryResult;
import com.omkar.durablejobs.webhook.WebhookProperties;
import com.omkar.durablejobs.worker.RetryPolicy;
import com.omkar.durablejobs.worker.RetryProperties;
import com.omkar.durablejobs.worker.WorkerLeaseProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobExecutionService {
    public enum CompletionStatus {
        APPLIED, STALE
    }

    public record CompletionResult(CompletionStatus status, RetryPolicy.Decision decision) {
    }

    private final JobRepository repository;
    private final JobAttemptRepository attemptRepository;
    private final RetryProperties retryProperties;
    private final RetryPolicy retryPolicy;
    private final Clock clock;
    private final WorkerLeaseProperties leaseProperties;

    public JobExecutionService(JobRepository repository, JobAttemptRepository attemptRepository,
                               RetryProperties retryProperties, RetryPolicy retryPolicy, Clock clock,
                               WorkerLeaseProperties leaseProperties, WebhookProperties webhookProperties) {
        if (leaseProperties.leaseDuration().compareTo(webhookProperties.exchangeTimeout()) <= 0) {
            throw new IllegalArgumentException("Worker lease duration must exceed webhook exchange timeout");
        }
        this.repository = repository;
        this.attemptRepository = attemptRepository;
        this.retryProperties = retryProperties;
        this.retryPolicy = retryPolicy;
        this.clock = clock;
        this.leaseProperties = leaseProperties;
    }

    @Transactional
    public Optional<ClaimedJob> claimNext() {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        List<ClaimCandidateView> result =
                repository.findClaimCandidatesForUpdate(now);

        if (result.isEmpty()) {
            return Optional.empty();
        }

        ClaimCandidateView candidate = result.getFirst();
        Job job = repository.findById(candidate.getId()).orElseThrow();
        int attemptNumber = attemptRepository.findLastAttemptNumber(job.getId()) + 1;
        JobAttempt attempt = attemptRepository.saveAndFlush(JobAttempt.builder()
                .job(job)
                .attemptNumber(attemptNumber)
                .claimedAt(now)
                .build());

        int updatedRows = repository.claimIfEligible(candidate.getId(), now, retryProperties.maxAttempts(),
                attempt.getId(), leaseProperties.leaseDuration().toNanos() / 1_000);
        if (updatedRows != 1) {
            throw new IllegalStateException("Locked job was not claimed");
        }

        // The bulk update clears the persistence context; reload the saved budget.
        Job claimedJob = repository.findById(candidate.getId()).orElseThrow();

        return Optional.of(new ClaimedJob(
                claimedJob.getId(), candidate.getPayload(), attempt.getId(), attemptNumber,
                claimedJob.getMaxAttempts()));
    }

    @Transactional
    public CompletionResult complete(ClaimedJob claim, DeliveryResult delivery, Instant finishedAt) {
        Objects.requireNonNull(claim, "Claim is required");
        Objects.requireNonNull(delivery, "Delivery result is required");
        Objects.requireNonNull(delivery.outcome(), "Delivery outcome is required");
        Instant finish = Objects.requireNonNull(finishedAt, "Finish time is required")
                .truncatedTo(ChronoUnit.MICROS);

        RetryPolicy.Decision decision = retryPolicy.decide(
                delivery.outcome(), claim.attemptNumber(), claim.maxAttempts(), finish);
        Instant nextAttemptAt = decision.nextAttemptAt() == null
                ? null : decision.nextAttemptAt().truncatedTo(ChronoUnit.MICROS);

        int completedJobs = repository.completeIfRunning(
                claim.id(), claim.attemptId(), decision.status(), nextAttemptAt);
        if (completedJobs == 0) {
            return new CompletionResult(CompletionStatus.STALE, null);
        }
        if (completedJobs != 1) {
            throw new IllegalStateException("Unexpected job completion update count: " + completedJobs);
        }

        // The job bulk update clears the persistence context; the database row lock remains held.
        int completedAttempts = attemptRepository.completeIfOpen(
                claim.attemptId(), claim.id(), claim.attemptNumber(), finish,
                delivery.outcome(), delivery.httpStatus(), delivery.reasonCode());
        if (completedAttempts != 1) {
            throw new IllegalStateException("Open attempt was not updated");
        }

        return new CompletionResult(CompletionStatus.APPLIED,
                new RetryPolicy.Decision(decision.status(), nextAttemptAt));
    }
}
