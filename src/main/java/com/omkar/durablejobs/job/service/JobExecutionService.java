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
import com.omkar.durablejobs.worker.RetryPolicy;
import com.omkar.durablejobs.worker.RetryProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class JobExecutionService {
    private final JobRepository repository;
    private final JobAttemptRepository attemptRepository;
    private final RetryProperties retryProperties;
    private final RetryPolicy retryPolicy;
    private final Clock clock;

    @Transactional
    public Optional<ClaimedJob> claimNext() {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        List<ClaimCandidateView> result =
                repository.findClaimCandidates(now, PageRequest.of(0, 1));

        if (result.isEmpty()) {
            return Optional.empty();
        }

        ClaimCandidateView candidate = result.getFirst();
        int updatedRows = repository.claimIfEligible(candidate.getId(), now, retryProperties.maxAttempts());
        if (updatedRows != 1) {
            return Optional.empty();
        }

        // The bulk claim clears the persistence context; reload the saved budget.
        Job job = repository.findById(candidate.getId()).orElseThrow();
        int attemptNumber = attemptRepository.findLastAttemptNumber(job.getId()) + 1;
        JobAttempt attempt = attemptRepository.saveAndFlush(JobAttempt.builder()
                .job(job)
                .attemptNumber(attemptNumber)
                .claimedAt(now)
                .build());

        return Optional.of(new ClaimedJob(
                job.getId(), candidate.getPayload(), attempt.getId(), attemptNumber, job.getMaxAttempts()));
    }

    @Transactional
    public RetryPolicy.Decision complete(ClaimedJob claim, DeliveryResult delivery, Instant finishedAt) {
        Objects.requireNonNull(claim, "Claim is required");
        Objects.requireNonNull(delivery, "Delivery result is required");
        Objects.requireNonNull(delivery.outcome(), "Delivery outcome is required");
        Instant finish = Objects.requireNonNull(finishedAt, "Finish time is required")
                .truncatedTo(ChronoUnit.MICROS);

        RetryPolicy.Decision decision = retryPolicy.decide(
                delivery.outcome(), claim.attemptNumber(), claim.maxAttempts(), finish);
        Instant nextAttemptAt = decision.nextAttemptAt() == null
                ? null : decision.nextAttemptAt().truncatedTo(ChronoUnit.MICROS);

        // Write the attempt directly before the job update clears the persistence context.
        int completedAttempts = attemptRepository.completeIfOpen(
                claim.attemptId(), claim.id(), claim.attemptNumber(), finish,
                delivery.outcome(), delivery.httpStatus(), delivery.reasonCode());
        if (completedAttempts != 1) {
            throw new IllegalStateException("Open attempt was not updated");
        }

        int completedJobs = repository.completeIfRunning(claim.id(), decision.status(), nextAttemptAt);
        if (completedJobs != 1) {
            // The attempt result must roll back if the job transition is rejected.
            throw new IllegalStateException("RUNNING job was not updated");
        }

        return new RetryPolicy.Decision(decision.status(), nextAttemptAt);
    }
}
