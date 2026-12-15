package com.airlinemanager.staff.adapter.out.persistence;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Registers this package's Spring Data repositories, including the interfaces nested in {@link PayrollSpringDataRepositories} and
 * {@link WorkforceSpringDataRepositories}.
 * Spring Boot's auto-configured scan skips nested repositories.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaRepositories(considerNestedRepositories = true)
class SpringDataRepositoriesConfig {
}
