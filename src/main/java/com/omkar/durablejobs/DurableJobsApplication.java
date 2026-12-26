package com.omkar.durablejobs;

import java.time.Clock;

import com.omkar.durablejobs.webhook.WebhookProperties;
import com.omkar.durablejobs.worker.RetryProperties;
import com.omkar.durablejobs.worker.RecoveryProperties;
import com.omkar.durablejobs.worker.WorkerLeaseProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
//@ConfigurationPropertiesScan
@EnableConfigurationProperties({WebhookProperties.class, RetryProperties.class, WorkerLeaseProperties.class,
        RecoveryProperties.class})
@EnableScheduling
public class DurableJobsApplication {

	public static void main(String[] args) {
		SpringApplication.run(DurableJobsApplication.class, args);
	}

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

}
