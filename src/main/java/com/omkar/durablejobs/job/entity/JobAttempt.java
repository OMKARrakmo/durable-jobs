package com.omkar.durablejobs.job.entity;

import com.omkar.durablejobs.common.enums.JobAttemptOutcome;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "job_attempts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JobAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "claimed_at", nullable = false, columnDefinition = "timestamptz")
    private Instant claimedAt;

    @Column(name = "finished_at", columnDefinition = "timestamptz")
    private Instant finishedAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "outcome", length = 20)
    private JobAttemptOutcome outcome;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "reason_code", length = 64)
    private String reasonCode;

    @Builder
    private JobAttempt(Job job, int attemptNumber, Instant claimedAt, Instant finishedAt,
                       JobAttemptOutcome outcome, Integer httpStatus, String reasonCode) {
        this.job = job;
        this.attemptNumber = attemptNumber;
        this.claimedAt = claimedAt;
        this.finishedAt = finishedAt;
        this.outcome = outcome;
        this.httpStatus = httpStatus;
        this.reasonCode = reasonCode;
    }
}
