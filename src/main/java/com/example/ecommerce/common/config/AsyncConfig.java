package com.example.ecommerce.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Enables {@code @Async} so slow side effects (e.g. sending notifications after an order event)
 * run on Spring Boot's auto-configured task executor instead of blocking the HTTP request thread.
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
