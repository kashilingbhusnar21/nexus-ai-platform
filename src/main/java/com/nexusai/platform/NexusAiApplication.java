package com.nexusai.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@ConfigurationPropertiesScan("com.nexusai.platform.config")
@EnableCaching
public class NexusAiApplication {

	public static void main(String[] args) {
		SpringApplication.run(NexusAiApplication.class, args);
	}
	

}
