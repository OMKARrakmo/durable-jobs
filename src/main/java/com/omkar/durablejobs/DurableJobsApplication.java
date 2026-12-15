package com.omkar.durablejobs;

import com.omkar.durablejobs.webhook.WebhookProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
//@ConfigurationPropertiesScan
@EnableConfigurationProperties(WebhookProperties.class)
public class DurableJobsApplication {

	public static void main(String[] args) {
		SpringApplication.run(DurableJobsApplication.class, args);
	}

}
