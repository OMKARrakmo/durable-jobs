package com.omkar.durablejobs.job.repository;

import java.time.Instant;
import java.util.UUID;

import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.common.enums.JobStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;


@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
        "durable-jobs.worker.enabled=false",
        "spring.datasource.url=jdbc:postgresql://localhost:5432/durable_jobs_test",
        "spring.datasource.username=${TEST_DB_USER}",
        "spring.datasource.password=${TEST_DB_PASSWORD}"
})
@Transactional
@Rollback
class JobRepositoryIntegrationTests {

    @Autowired
    private JobRepository repository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void persistsAndReloadsJobWithJsonObject() throws Exception {
        assertEquals("durable_jobs_test",
                entityManager.createNativeQuery("SELECT current_database()", String.class).getSingleResult());
        Instant createdAt = Instant.parse("2026-12-10T12:34:56.123456Z");
        String payload = """
                {"event":"created","details":{"count":2,"enabled":true,"tags":["a","b"]}}
                """;
        Job job = new Job(payload, createdAt);

        Job saved = repository.saveAndFlush(job);
        UUID id = saved.getId();
        assertNotNull(id);
        entityManager.clear();

        Job reloaded = repository.findById(id).orElseThrow();
        assertEquals(id, reloaded.getId());
        assertEquals(JobStatus.QUEUED, reloaded.getStatus());
        assertEquals(createdAt, reloaded.getCreatedAt());
        JsonMapper jsonMapper = JsonMapper.builder().build();
        assertEquals(jsonMapper.readTree(payload), jsonMapper.readTree(reloaded.getPayload()));

        Object[] stored = (Object[]) entityManager.createNativeQuery("""
                SELECT jsonb_typeof(payload), status FROM jobs WHERE id = :id
                """).setParameter("id", id).getSingleResult();
        assertEquals("object", stored[0]);
        assertEquals("QUEUED", stored[1]);
    }
}
