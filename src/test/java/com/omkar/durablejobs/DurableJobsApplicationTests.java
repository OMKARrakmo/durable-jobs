package com.omkar.durablejobs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
		"durable-jobs.worker.enabled=false",
		"spring.datasource.url=jdbc:postgresql://localhost:5432/durable_jobs_test",
		"spring.datasource.username=${TEST_DB_USER:postgres}",
		"spring.datasource.password=${TEST_DB_PASSWORD}"
})
class DurableJobsApplicationTests {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void contextLoads() {
		assertEquals("durable_jobs_test", jdbcTemplate.queryForObject("SELECT current_database()", String.class));
	}

}
