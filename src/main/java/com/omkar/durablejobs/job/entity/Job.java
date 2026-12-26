package com.omkar.durablejobs.job.entity;

import com.omkar.durablejobs.common.enums.JobStatus;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "jobs")
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private JobStatus status;

    @Column(name = "created_at", nullable = false, columnDefinition = "timestamptz")
    private Instant createdAt;

    @Column(name = "next_attempt_at", columnDefinition = "timestamptz")
    private Instant nextAttemptAt;

    @Column(name = "max_attempts")
    private Integer maxAttempts;

    @Column(name = "current_attempt_id")
    private UUID currentAttemptId;

    @Column(name = "lease_expires_at", columnDefinition = "timestamptz")
    private Instant leaseExpiresAt;

    protected Job() {
    }

    public Job(String payload, Instant createdAt) {
        this.payload = payload;
        this.status = JobStatus.QUEUED;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getPayload() {
        return payload;
    }

    public JobStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public UUID getCurrentAttemptId() {
        return currentAttemptId;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }
}
