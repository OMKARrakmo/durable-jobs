package com.omkar.durablejobs.job.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import com.omkar.durablejobs.job.dto.ClaimedJob;
import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.job.repository.JobRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
        "durable-jobs.worker.enabled=false",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/durable_jobs_test",
        "spring.datasource.username=${TEST_DB_USER:postgres}",
        "spring.datasource.password=${TEST_DB_PASSWORD}"
})
class JobClaimConcurrencyIntegrationTests {

    @Autowired
    private JobRepository repository;

    @Autowired
    private JobExecutionService executionService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanBeforeEachTest() {
        cleanTables();
    }

    @AfterEach
    void cleanAfterEachTest() {
        cleanTables();
    }

    private void cleanTables() {
        assertEquals("durable_jobs_test", jdbcTemplate.queryForObject("SELECT current_database()", String.class));
        jdbcTemplate.update("delete from job_attempts");
        jdbcTemplate.update("delete from jobs");
    }

    @Test
    void workerBSkipsJobLockedByWorkerAAndClaimsNextJob() throws Exception {
        Instant base = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Job job1 = repository.saveAndFlush(new Job("{\"event\":\"first\"}", base));
        Job job2 = repository.saveAndFlush(new Job("{\"event\":\"second\"}", base.plusSeconds(1)));
        UUID job1Id = job1.getId();
        UUID job2Id = job2.getId();

        TransactionStatus workerATx = transactionManager.getTransaction(new DefaultTransactionDefinition());
        Thread workerBThread = null;
        try {
            var candidates = repository.findClaimCandidatesForUpdate(Instant.now());
            assertEquals(1, candidates.size());
            assertEquals(job1Id, candidates.getFirst().getId());

            FutureTask<Optional<ClaimedJob>> secondWorker = new FutureTask<>(executionService::claimNext);
            workerBThread = new Thread(secondWorker);
            workerBThread.start();
            Optional<ClaimedJob> workerBClaim = secondWorker.get(10, TimeUnit.SECONDS);

            assertTrue(workerBClaim.isPresent());
            assertEquals(job2Id, workerBClaim.get().id());
        } finally {
            transactionManager.rollback(workerATx);
            if (workerBThread != null) {
                workerBThread.join(10_000);
                assertFalse(workerBThread.isAlive(), "Worker B did not finish");
            }
        }

        Optional<ClaimedJob> claim = executionService.claimNext();
        assertTrue(claim.isPresent());
        assertEquals(job1Id, claim.get().id());
    }
}
