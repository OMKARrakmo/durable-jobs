package com.omkar.durablejobs;

import com.omkar.durablejobs.webhook.WebhookProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
//@ConfigurationPropertiesScan
@EnableConfigurationProperties(WebhookProperties.class)
@EnableScheduling
public class DurableJobsApplication {

	public static void main(String[] args) {
		SpringApplication.run(DurableJobsApplication.class, args);
	}

}
