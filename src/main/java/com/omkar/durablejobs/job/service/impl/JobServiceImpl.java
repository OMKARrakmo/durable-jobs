package com.omkar.durablejobs.job.service.impl;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import com.omkar.durablejobs.common.exception.JobNotFoundException;
import com.omkar.durablejobs.job.dto.CreateJobRequest;
import com.omkar.durablejobs.job.dto.JobAttemptResponse;
import com.omkar.durablejobs.job.dto.JobAttemptHistoryResponse;
import com.omkar.durablejobs.job.dto.JobResponse;
import com.omkar.durablejobs.job.entity.Job;
import com.omkar.durablejobs.job.repository.JobAttemptRepository;
import com.omkar.durablejobs.job.repository.JobRepository;
import com.omkar.durablejobs.job.service.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class JobServiceImpl implements JobService {
    private static final int MAX_PAYLOAD_BYTES = 65_536;
    private final JobRepository repository;
    private final JobAttemptRepository attemptRepository;
    private final JsonMapper jsonMapper;


    @Override
    @Transactional
    public JobResponse create(CreateJobRequest request) {
        if (request == null || request.payload() == null || !request.payload().isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload must be a JSON object");
        }
        String payload = jsonMapper.writer().without(SerializationFeature.INDENT_OUTPUT)
                .writeValueAsString(request.payload());
        if (payload.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payload exceeds 65536 UTF-8 bytes");
        }
        Job saved = repository.save(new Job(payload, Instant.now().truncatedTo(ChronoUnit.MICROS)));
        return toResponse(saved);
    }

    @Override
    public JobResponse getById(UUID id) {
        return toResponse(repository.findById(id).orElseThrow(() -> new JobNotFoundException(id)));
    }

    @Override
    @Transactional(readOnly = true)
    public JobAttemptHistoryResponse getAttempts(UUID id) {
        Job job = repository.findById(id).orElseThrow(() -> new JobNotFoundException(id));
        List<JobAttemptResponse> attempts = attemptRepository.findByJob_IdOrderByAttemptNumberAsc(id).stream()
                .map(attempt -> new JobAttemptResponse(
                        attempt.getId(), attempt.getAttemptNumber(), attempt.getClaimedAt(),
                        attempt.getFinishedAt(), attempt.getOutcome(),
                        attempt.getHttpStatus(), attempt.getReasonCode()))
                .toList();
        return new JobAttemptHistoryResponse(job.getId(), job.getStatus(), job.getMaxAttempts(), attempts);
    }


    // helper method to convert Job entity to JobResponse DTO
    private JobResponse toResponse(Job job) {
        return new JobResponse(job.getId(), job.getStatus(),
                jsonMapper.readTree(job.getPayload()), job.getCreatedAt());
    }
}

