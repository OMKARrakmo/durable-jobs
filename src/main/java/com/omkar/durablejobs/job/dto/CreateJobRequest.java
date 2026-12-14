package com.omkar.durablejobs.job.dto;

import tools.jackson.databind.JsonNode;

public record CreateJobRequest(JsonNode payload) {
}
