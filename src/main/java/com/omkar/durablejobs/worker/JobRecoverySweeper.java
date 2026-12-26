package com.omkar.durablejobs.worker;

import com.omkar.durablejobs.job.service.JobRecoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "durable-jobs.worker", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class JobRecoverySweeper {
    private final JobRecoveryService recoveryService;

    @Scheduled(fixedDelayString = "${durable-jobs.recovery.sweep-interval}")
    public void sweep() {
        try {
            int recovered = recoveryService.recoverBatch();
            if (recovered > 0) {
                log.info("Job recovery=committed recoveredJobs={}", recovered);
            }
        } catch (RuntimeException exception) {
            log.error("Job recovery=failed errorType={}", exception.getClass().getSimpleName());
        }
    }
}
