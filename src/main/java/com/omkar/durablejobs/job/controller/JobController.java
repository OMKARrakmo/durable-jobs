package com.omkar.durablejobs.job.controller;

import java.net.URI;
import java.util.UUID;
import com.omkar.durablejobs.job.dto.CreateJobRequest;
import com.omkar.durablejobs.job.dto.JobAttemptHistoryResponse;
import com.omkar.durablejobs.job.dto.JobResponse;
import com.omkar.durablejobs.job.service.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {
    private final JobService service;


    @PostMapping
    public ResponseEntity<JobResponse> create(@RequestBody CreateJobRequest request) {
        JobResponse response = service.create(request);
        // The service proxy has committed before control returns here.
        return ResponseEntity.accepted().location(URI.create("/api/jobs/" + response.id())).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<JobResponse> getById(@PathVariable String id) {
        return ResponseEntity.ok(service.getById(parseUuid(id)));
    }

    @GetMapping("/{id}/attempts")
    public ResponseEntity<JobAttemptHistoryResponse> getAttempts(@PathVariable String id) {
        return ResponseEntity.ok(service.getAttempts(parseUuid(id)));
    }

    private UUID parseUuid(String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid UUID");
        }
        if (!uuid.toString().equalsIgnoreCase(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid UUID");
        }
        return uuid;
    }


}

