package com.omkar.durablejobs.job.repository;

import java.util.UUID;

import com.omkar.durablejobs.job.entity.Job;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRepository extends JpaRepository<Job, UUID> {
}
