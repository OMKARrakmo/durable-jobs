package com.omkar.durablejobs.job.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.common.enums.JobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, UUID> {

    interface ClaimCandidateView {
        UUID getId();

        String getPayload();
    }

    @Query(value = """
            select j.id as id, cast(j.payload as text) as payload
            from jobs j
            where j.status = 'QUEUED'
               or (j.status = 'RETRY_WAIT' and j.next_attempt_at <= :now)
            order by
                case when j.status = 'QUEUED'
                     then j.created_at
                     else j.next_attempt_at
                end asc,
                j.id asc
            limit 1
            for update skip locked
            """, nativeQuery = true)
    List<ClaimCandidateView> findClaimCandidatesForUpdate(@Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Job j
            set j.status = RUNNING,
                j.nextAttemptAt = null,
                j.maxAttempts = coalesce(j.maxAttempts, :configuredMaxAttempts)
            where j.id = :id
              and (
                  j.status = QUEUED
                  or (
                      j.status = RETRY_WAIT
                      and j.nextAttemptAt <= :now
                  )
              )
            """)
    int claimIfEligible(
            @Param("id") UUID id,
            @Param("now") Instant now,
            @Param("configuredMaxAttempts") int configuredMaxAttempts);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Job j
            set j.status = :status,
                j.nextAttemptAt = :nextAttemptAt
            where j.id = :id
              and j.status = RUNNING
            """)
    int completeIfRunning(
            @Param("id") UUID id,
            @Param("status") JobStatus status,
            @Param("nextAttemptAt") Instant nextAttemptAt);

}
