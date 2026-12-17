package com.omkar.durablejobs.job.repository;

import java.util.Optional;
import java.util.UUID;

import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.common.enums.JobStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, UUID> {

    interface QueuedJobView {
        UUID getId();

        String getPayload();
    }

    Optional<QueuedJobView> findFirstByStatusOrderByCreatedAtAscIdAsc(JobStatus status);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Job j
            set j.status = RUNNING
            where j.id = :id
              and j.status = QUEUED
            """)
    int claimIfQueued(@Param("id") UUID id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Job j
            set j.status = :outcome
            where j.id = :id
              and j.status = RUNNING
            """)
    int completeIfRunning(@Param("id") UUID id, @Param("outcome") JobStatus outcome);

}
