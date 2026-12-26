package com.omkar.durablejobs.job.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;
import com.omkar.durablejobs.job.entity.JobAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobAttemptRepository extends JpaRepository<JobAttempt, UUID> {

    List<JobAttempt> findByJob_IdOrderByAttemptNumberAsc(UUID jobId);

    @Query("""
            select a from JobAttempt a
            where a.id = :attemptId and a.job.id = :jobId
              and a.finishedAt is null and a.outcome is null
              and a.httpStatus is null and a.reasonCode is null
            """)
    Optional<JobAttempt> findOpenAttempt(
            @Param("attemptId") UUID attemptId, @Param("jobId") UUID jobId);

    @Query("""
            select coalesce(max(a.attemptNumber), 0)
            from JobAttempt a
            where a.job.id = :jobId
            """)
    int findLastAttemptNumber(@Param("jobId") UUID jobId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update JobAttempt a
            set a.finishedAt = :finishedAt,
                a.outcome = :outcome,
                a.httpStatus = :httpStatus,
                a.reasonCode = :reasonCode
            where a.id = :attemptId
              and a.job.id = :jobId
              and a.attemptNumber = :attemptNumber
              and a.finishedAt is null
              and a.outcome is null
            """)
    int completeIfOpen(
            @Param("attemptId") UUID attemptId,
            @Param("jobId") UUID jobId,
            @Param("attemptNumber") int attemptNumber,
            @Param("finishedAt") Instant finishedAt,
            @Param("outcome") JobAttemptOutcome outcome,
            @Param("httpStatus") Integer httpStatus,
            @Param("reasonCode") String reasonCode);
}
