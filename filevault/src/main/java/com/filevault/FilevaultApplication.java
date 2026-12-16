package com.filevault;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Secure File Vault — Application Entrypoint.
 *
 * <p>
 * This is the main class that bootstraps the entire Spring Boot application.
 * {@code @SpringBootApplication} combines three core annotations:
 * <ul>
 * <li>{@code @Configuration} — Marks this as a configuration source.</li>
 * <li>{@code @EnableAutoConfiguration} — Auto-configures beans from classpath
 * dependencies.</li>
 * <li>{@code @ComponentScan} — Scans {@code com.filevault.*} for Spring-managed
 * components.</li>
 * </ul>
 *
 * <p>
 * {@code @EnableConfigurationProperties} activates type-safe binding of custom
 * {@code filevault.*} properties from {@code application.yaml} to Java
 * configuration classes.
 */

@SpringBootApplication
@EnableConfigurationProperties
@EnableAsync
public class FilevaultApplication {

	public static void main(String[] args) {
		SpringApplication.run(FilevaultApplication.class, args);
	}

}
