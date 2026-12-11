package com.airlinemanager.auth.config;

import com.airlinemanager.auth.adapter.out.security.BCryptPasswordHasher;
import com.airlinemanager.auth.adapter.out.security.JwtAccessTokenIssuer;
import com.airlinemanager.auth.application.port.in.LogInUseCase;
import com.airlinemanager.auth.application.port.in.RegisterUserUseCase;
import com.airlinemanager.auth.application.port.out.AccessTokenIssuer;
import com.airlinemanager.auth.application.port.out.PasswordHasher;
import com.airlinemanager.auth.application.port.out.UserAccountRepository;
import com.airlinemanager.auth.application.service.LogInService;
import com.airlinemanager.auth.application.service.RegisterUserService;
import com.airlinemanager.domaincore.DomainEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    PasswordHasher passwordHasher(@Value("${app.security.bcrypt-cost:10}") int cost) {
        return new BCryptPasswordHasher(cost);
    }

    @Bean
    AccessTokenIssuer accessTokenIssuer(JwtProperties jwt, Clock clock) {
        return new JwtAccessTokenIssuer(jwt.secret(), jwt.issuer(), jwt.ttl(), clock);
    }

    @Bean
    RegisterUserUseCase registerUserUseCase(UserAccountRepository userAccounts,
                                            PasswordHasher passwordHasher,
                                            AccessTokenIssuer accessTokenIssuer,
                                            DomainEventPublisher eventPublisher,
                                            Clock clock) {
        return new RegisterUserService(userAccounts, passwordHasher, accessTokenIssuer, eventPublisher, clock);
    }

    @Bean
    LogInUseCase logInUseCase(UserAccountRepository userAccounts,
                              PasswordHasher passwordHasher,
                              AccessTokenIssuer accessTokenIssuer) {
        return new LogInService(userAccounts, passwordHasher, accessTokenIssuer);
    }
}
