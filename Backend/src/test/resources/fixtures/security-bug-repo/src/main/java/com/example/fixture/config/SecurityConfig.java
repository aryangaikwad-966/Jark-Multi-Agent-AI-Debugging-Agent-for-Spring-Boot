package com.example.fixture.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Seeded-bug fixture for the Jark benchmark dataset
 * ({@code evaluation/benchmark/multillm-scenarios.json}).
 *
 * <p>Scenario sec-02: ADMIN-only paths are open to any authenticated user —
 * {@code requestMatchers("/api/admin/**").authenticated()} should be
 * {@code hasRole("ADMIN")}. Scenario sec-01: no rule restricts
 * {@code DELETE /users/*} to ADMIN either — the only gate is authentication,
 * and {@code UserController.deleteUser} itself carries no {@code @PreAuthorize}.
 *
 * <p>This fixture is a parse/inspect corpus for the benchmark, not a runnable
 * application (there is no {@code @SpringBootApplication} class here).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // SEEDED BUG (Jark benchmark sec-02): ADMIN-only reporting
                // endpoints are reachable by any authenticated user.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/admin/**").authenticated()
                        .anyRequest().authenticated())
                .httpBasic(basic -> {
                });
        return http.build();
    }
}
