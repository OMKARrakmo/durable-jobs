package com.omkar.durablejobs.job.repository;

import java.util.UUID;

import com.omkar.durablejobs.job.entity.JobAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobAttemptRepository extends JpaRepository<JobAttempt, UUID> {
}
