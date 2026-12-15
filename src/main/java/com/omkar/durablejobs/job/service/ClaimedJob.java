package com.omkar.durablejobs.job.service;

import java.util.UUID;

public record ClaimedJob(UUID id, String payload) {
}
