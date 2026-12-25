package com.omkar.durablejobs.worker;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.job.service.JobExecutionService;
import com.omkar.durablejobs.job.service.JobExecutionService.CompletionResult;
import com.omkar.durablejobs.job.service.JobExecutionService.CompletionStatus;
import com.omkar.durablejobs.webhook.DeliveryResult;
import com.omkar.durablejobs.webhook.WebhookClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "durable-jobs.worker", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class JobWorker {
    private final JobExecutionService executionService;
    private final WebhookClient webhookClient;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${durable-jobs.worker.poll-delay}")
    public void poll() {
        Optional<ClaimedJob> claim;
        try {
            claim = executionService.claimNext();
        } catch (RuntimeException exception) {
            log.error("Job claim persistence=failed errorType={}", exception.getClass().getSimpleName());
            return;
        }

        if (claim.isEmpty()) {
            return;
        }

        ClaimedJob job = claim.get();
        DeliveryResult delivery;
        try {
            delivery = webhookClient.deliver(job.id(), job.payload());
        } catch (RuntimeException exception) {
            log.error("Job id={} attemptId={} attemptNumber={} execution=failed stage=delivery errorType={}",
                    job.id(), job.attemptId(), job.attemptNumber(), exception.getClass().getSimpleName());
            return;
        }
        Instant finishedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);

        try {
            CompletionResult result = executionService.complete(job, delivery, finishedAt);
            if (result.status() == CompletionStatus.STALE) {
                log.info("Job id={} attemptId={} attemptNumber={} outcome={} completion=stale",
                        job.id(), job.attemptId(), job.attemptNumber(), delivery.outcome());
                return;
            }
            log.info("Job id={} attemptId={} attemptNumber={} outcome={} status={} nextAttemptAt={} completion=applied",
                    job.id(), job.attemptId(), job.attemptNumber(), delivery.outcome(),
                    result.decision().status(), result.decision().nextAttemptAt());
        } catch (RuntimeException exception) {
            log.error("Job id={} attemptId={} attemptNumber={} outcome={} completion=persistence_failed errorType={}",
                    job.id(), job.attemptId(), job.attemptNumber(), delivery.outcome(),
                    exception.getClass().getSimpleName());
        }
    }
}
