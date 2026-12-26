package com.omkar.durablejobs.job.service;


import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
        "durable-jobs.worker.enabled=false",
        "durable-jobs.recovery.batch-size=2",
        "durable-jobs.retry.initial-delay=5s",
        "durable-jobs.retry.max-delay=60s",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/durable_jobs_test",
        "spring.datasource.username=${TEST_DB_USER}",
        "spring.datasource.password=${TEST_DB_PASSWORD}"
})
public class JobRecoveryIntegrationTests {

    @Autowired
    private JobRecoveryService jobRecoveryService;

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
    void expiredJobShouldBeRecovered() {


        UUID jobId = UUID.randomUUID();
        UUID jobAttemptId = UUID.randomUUID();

        jdbcTemplate.update("""
                     INSERT INTO jobs (
                         id, payload, status, created_at, max_attempts,
                         current_attempt_id, lease_expires_at         
                     ) VALUES (
                     ?,'{}'::jsonb,'RUNNING',
                     clock_timestamp() - interval  '2 minutes',
                     3,?,clock_timestamp() - interval  '1 minutes'
                    )
""",jobId,jobAttemptId);


        jdbcTemplate.update("""
                    INSERT INTO job_attempts( id, job_id, attempt_number, claimed_at
                    )  VALUES ( 
                        ?,?,1,clock_timestamp()-interval  '2 minutes')
                    
""",jobAttemptId,jobId);

        int recovered = jobRecoveryService.recoverBatch();
        assertEquals(1, recovered);

        String storedStatus = jdbcTemplate.queryForObject("select status FROM jobs WHERE id = ? ", String.class, jobId);
        assertEquals("RETRY_WAIT", storedStatus);

        String storedStatusAttempt = jdbcTemplate.queryForObject("select outcome FROM job_attempts WHERE id = ? ", String.class, jobAttemptId);
        assertEquals("ABANDONED", storedStatusAttempt);

        Boolean ownershipCleared = jdbcTemplate.queryForObject("""
            SELECT current_attempt_id IS NULL 
              AND lease_expires_at IS NULL
            FROM jobs
            where id = ?
            """, Boolean.class,jobId);

        assertEquals(Boolean.TRUE, ownershipCleared);

        Boolean retryDelayCorrect = jdbcTemplate.queryForObject("""
        SELECT j.next_attempt_at = a.finished_at + interval '5 seconds'
        FROM jobs j
        JOIN job_attempts a ON a.job_id = j.id
        WHERE j.id = ? AND a.id = ?
        """, Boolean.class, jobId, jobAttemptId);

        assertEquals(Boolean.TRUE, retryDelayCorrect);

    }

    @Test
    void exhaustedSavedBudgetShouldFailWithoutCreatingAnotherAttempt() {
        UUID jobId = UUID.randomUUID();
        UUID attemptId = UUID.randomUUID();

        jdbcTemplate.update("""
                INSERT INTO jobs (id, payload, status, created_at, max_attempts,
                                  current_attempt_id, lease_expires_at)
                VALUES (?, '{}'::jsonb, 'RUNNING', clock_timestamp() - interval '2 minutes',
                        1, ?, clock_timestamp() - interval '1 minute')
                """, jobId, attemptId);
        jdbcTemplate.update("""
                INSERT INTO job_attempts (id, job_id, attempt_number, claimed_at)
                VALUES (?, ?, 1, clock_timestamp() - interval '2 minutes')
                """, attemptId, jobId);

        assertEquals(1, jobRecoveryService.recoverBatch());

        assertEquals("FAILED", jdbcTemplate.queryForObject(
                "SELECT status FROM jobs WHERE id = ?", String.class, jobId));
        assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject("""
                SELECT next_attempt_at IS NULL AND current_attempt_id IS NULL
                       AND lease_expires_at IS NULL AND max_attempts = 1
                FROM jobs WHERE id = ?
                """, Boolean.class, jobId));
        assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject("""
                SELECT outcome = 'ABANDONED' AND finished_at IS NOT NULL
                       AND http_status IS NULL AND reason_code = 'LEASE_EXPIRED'
                FROM job_attempts WHERE id = ? AND job_id = ?
                """, Boolean.class, attemptId, jobId));
        assertEquals(1L, jdbcTemplate.queryForObject(
                "SELECT count(*) FROM job_attempts WHERE job_id = ?", Long.class, jobId));
    }

    @Test
    void batchShouldRecoverOnlyTheTwoOldestEligibleJobs() {
        UUID oldestJob = UUID.randomUUID();
        UUID secondJob = UUID.randomUUID();
        UUID thirdJob = UUID.randomUUID();
        UUID unexpiredJob = UUID.randomUUID();
        UUID completedJob = UUID.randomUUID();
        UUID oldestAttempt = UUID.randomUUID();
        UUID secondAttempt = UUID.randomUUID();
        UUID thirdAttempt = UUID.randomUUID();
        UUID unexpiredAttempt = UUID.randomUUID();
        UUID completedAttempt = UUID.randomUUID();

        // Deliberately insert out of expiry order; created_at is the same for all jobs.
        jdbcTemplate.update("""
                INSERT INTO jobs (id, payload, status, created_at, max_attempts,
                                  current_attempt_id, lease_expires_at)
                VALUES
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() - interval '1 minute'),
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() - interval '3 minutes'),
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() + interval '1 day'),
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() - interval '2 minutes'),
                    (?, '{}'::jsonb, 'SUCCEEDED', now(), 3, NULL, NULL)
                """, thirdJob, thirdAttempt, oldestJob, oldestAttempt,
                unexpiredJob, unexpiredAttempt, secondJob, secondAttempt, completedJob);
        jdbcTemplate.update("""
                INSERT INTO job_attempts (id, job_id, attempt_number, claimed_at)
                VALUES (?, ?, 1, now() - interval '4 minutes'),
                       (?, ?, 1, now() - interval '4 minutes'),
                       (?, ?, 1, now() - interval '4 minutes'),
                       (?, ?, 1, now() - interval '4 minutes')
                """, oldestAttempt, oldestJob, secondAttempt, secondJob,
                thirdAttempt, thirdJob, unexpiredAttempt, unexpiredJob);
        jdbcTemplate.update("""
                INSERT INTO job_attempts (id, job_id, attempt_number, claimed_at,
                                          finished_at, outcome, http_status)
                VALUES (?, ?, 1, now() - interval '4 minutes',
                        now() - interval '3 minutes', 'SUCCEEDED', 204)
                """, completedAttempt, completedJob);

        var untouchedJobs = jdbcTemplate.queryForList(
                "SELECT * FROM jobs WHERE id IN (?, ?, ?) ORDER BY id",
                thirdJob, unexpiredJob, completedJob);
        var untouchedAttempts = jdbcTemplate.queryForList(
                "SELECT * FROM job_attempts WHERE job_id IN (?, ?, ?) ORDER BY id",
                thirdJob, unexpiredJob, completedJob);

        assertEquals(2, jobRecoveryService.recoverBatch());

        assertEquals(2L, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM jobs
                WHERE id IN (?, ?) AND status = 'RETRY_WAIT'
                  AND current_attempt_id IS NULL AND lease_expires_at IS NULL
                """, Long.class, oldestJob, secondJob));
        assertEquals(2L, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM job_attempts
                WHERE id IN (?, ?) AND outcome = 'ABANDONED' AND finished_at IS NOT NULL
                """, Long.class, oldestAttempt, secondAttempt));
        assertEquals(untouchedJobs, jdbcTemplate.queryForList(
                "SELECT * FROM jobs WHERE id IN (?, ?, ?) ORDER BY id",
                thirdJob, unexpiredJob, completedJob));
        assertEquals(untouchedAttempts, jdbcTemplate.queryForList(
                "SELECT * FROM job_attempts WHERE job_id IN (?, ?, ?) ORDER BY id",
                thirdJob, unexpiredJob, completedJob));
    }

    @Test
    void missingOwnerAttemptShouldRollBackEarlierChangesInTheBatch() {
        UUID firstJob = UUID.randomUUID();
        UUID firstAttempt = UUID.randomUUID();
        UUID brokenJob = UUID.randomUUID();
        UUID missingAttempt = UUID.randomUUID();

        jdbcTemplate.update("""
                INSERT INTO jobs (id, payload, status, created_at, max_attempts,
                                  current_attempt_id, lease_expires_at)
                VALUES
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() - interval '2 minutes'),
                    (?, '{}'::jsonb, 'RUNNING', now(), 3, ?, now() - interval '1 minute')
                """, firstJob, firstAttempt, brokenJob, missingAttempt);
        jdbcTemplate.update("""
                INSERT INTO job_attempts (id, job_id, attempt_number, claimed_at)
                VALUES (?, ?, 1, now() - interval '3 minutes')
                """, firstAttempt, firstJob);
        // No attempt row for missingAttempt: the second job must fail after the first is processed.
        var jobsBefore = jdbcTemplate.queryForList("SELECT * FROM jobs ORDER BY id");
        var attemptsBefore = jdbcTemplate.queryForList("SELECT * FROM job_attempts ORDER BY id");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class, () -> jobRecoveryService.recoverBatch());

        assertEquals("Recovery owner has no open attempt", exception.getMessage());
        // The service transaction has ended: these reads check rollback, not uncommitted changes.
        assertEquals(jobsBefore, jdbcTemplate.queryForList("SELECT * FROM jobs ORDER BY id"));
        assertEquals(attemptsBefore, jdbcTemplate.queryForList("SELECT * FROM job_attempts ORDER BY id"));
    }


}
