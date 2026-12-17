package com.omkar.durablejobs.worker;

import java.util.Optional;

import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import com.omkar.durablejobs.job.service.JobExecutionService;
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

    @Scheduled(fixedDelayString = "${durable-jobs.worker.poll-delay:2s}")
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
        DeliveryResult delivery = webhookClient.deliver(job.payload());
        JobStatus outcome = delivery.outcome() == JobAttemptOutcome.SUCCEEDED
                ? JobStatus.SUCCEEDED : JobStatus.FAILED;

        try {
            boolean completed = executionService.complete(job.id(), outcome);
            if (completed) {
                log.info("Job id={} outcome={} persistence=updated", job.id(), outcome);
            } else {
                log.warn("Job id={} outcome={} persistence=zero_rows", job.id(), outcome);
            }
        } catch (RuntimeException exception) {
            log.error("Job id={} outcome={} persistence=failed errorType={}",
                    job.id(), outcome, exception.getClass().getSimpleName());
        }
    }
}
