package com.omkar.durablejobs.job.service;

import java.time.Instant;
import java.util.UUID;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.common.enums.JobStatus;
import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.job.entity.JobAttempt;
import com.omkar.durablejobs.job.repository.JobAttemptRepository;
import com.omkar.durablejobs.job.repository.JobRepository;
import com.omkar.durablejobs.webhook.DeliveryResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
        "durable-jobs.worker.enabled=false",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/durable_jobs_test",
        "spring.datasource.username=${TEST_DB_USER}",
        "spring.datasource.password=${TEST_DB_PASSWORD}"
})
class JobCompletionRollbackIntegrationTests {

    @Autowired
    private JobRepository repository;

    @Autowired
    private JobAttemptRepository attemptRepository;

    @Autowired
    private JobExecutionService executionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID jobId;

    @BeforeEach
    void cleanBeforeEachTest() {
        assertEquals("durable_jobs_test",
                jdbcTemplate.queryForObject("SELECT current_database()", String.class));
        jdbcTemplate.update("delete from job_attempts");
        jdbcTemplate.update("delete from jobs");
    }

    @AfterEach
    void cleanUp() {
        if (jobId != null) {
            jdbcTemplate.update("delete from job_attempts where job_id = ?", jobId);
            jdbcTemplate.update("delete from jobs where id = ?", jobId);
        }
    }

    @Test
    void rejectedJobCompletionRollsBackAttemptResult() {
        Job job = repository.saveAndFlush(new Job("{}", Instant.now()));
        jobId = job.getId();
        ClaimedJob claim = executionService.claimNext().orElseThrow();
        assertEquals(jobId, claim.id());

        // Make the second completion update fail after the attempt update succeeds.
        assertEquals(1, jdbcTemplate.update("""
                update jobs
                set status = 'FAILED', current_attempt_id = null, lease_expires_at = null
                where id = ?
                """, jobId));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> executionService.complete(claim,
                        new DeliveryResult(JobAttemptOutcome.SUCCEEDED, 204, null), Instant.now()));
        assertEquals("RUNNING job was not updated", failure.getMessage());

        // No test transaction: these reads happen after the service transaction rolls back.
        Job storedJob = repository.findById(jobId).orElseThrow();
        assertEquals(JobStatus.FAILED, storedJob.getStatus());
        assertEquals(Integer.valueOf(claim.maxAttempts()), storedJob.getMaxAttempts());
        assertNull(storedJob.getNextAttemptAt());

        JobAttempt storedAttempt = attemptRepository.findById(claim.attemptId()).orElseThrow();
        assertNull(storedAttempt.getFinishedAt());
        assertNull(storedAttempt.getOutcome());
        assertNull(storedAttempt.getHttpStatus());
        assertNull(storedAttempt.getReasonCode());
    }
}
