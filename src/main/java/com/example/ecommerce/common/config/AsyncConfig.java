package com.example.ecommerce.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Enables {@code @Async}, so slow side effects (e.g. notifications after an order event) run on Spring Boot's
 * auto-configured task executor instead of the HTTP request thread. Uncaught errors in void async methods are logged.
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
