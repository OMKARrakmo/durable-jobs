package com.omkar.durablejobs.job.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.omkar.durablejobs.common.enums.JobStatus;
import com.omkar.durablejobs.job.entity.Job;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, UUID> {

    interface RecoveryCandidateView {
        UUID getId();
    }

    @Query(value = "select clock_timestamp()", nativeQuery = true)
    Instant recoveryTimestamp();

    @Query(value = """
            select j.id as id
            from jobs j
            where j.status = 'RUNNING'
              and j.lease_expires_at <= :cutoff
            order by j.lease_expires_at, j.id
            limit :batchSize
            for update skip locked
            """, nativeQuery = true)
    List<RecoveryCandidateView> findExpiredJobsForUpdate(
            @Param("cutoff") Instant cutoff, @Param("batchSize") int batchSize);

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
    @Query(value = """
            update jobs
            set status = 'RUNNING',
                next_attempt_at = null,
                max_attempts = coalesce(max_attempts, :configuredMaxAttempts),
                current_attempt_id = :attemptId,
                lease_expires_at = clock_timestamp() + :leaseDurationMicros * interval '1 microsecond'
            where id = :id
              and (
                  status = 'QUEUED'
                  or (
                      status = 'RETRY_WAIT'
                      and next_attempt_at <= :now
                  )
              )
            """, nativeQuery = true)
    int claimIfEligible(
            @Param("id") UUID id,
            @Param("now") Instant now,
            @Param("configuredMaxAttempts") int configuredMaxAttempts,
            @Param("attemptId") UUID attemptId,
            @Param("leaseDurationMicros") long leaseDurationMicros);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Job j
            set j.status = :status,
                j.nextAttemptAt = :nextAttemptAt,
                j.currentAttemptId = null,
                j.leaseExpiresAt = null
            where j.id = :id
              and j.status = RUNNING
              and j.currentAttemptId = :attemptId
            """)
    int completeIfRunning(
            @Param("id") UUID id,
            @Param("attemptId") UUID attemptId,
            @Param("status") JobStatus status,
            @Param("nextAttemptAt") Instant nextAttemptAt);

}
