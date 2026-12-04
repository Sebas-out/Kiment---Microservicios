package com.kiments.billing.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

    private final BillingJwtAuthenticationConverter jwtAuthenticationConverter;
    private final ServiceTokenAuthenticationFilter serviceTokenFilter;
    private final SecurityProblemWriter problemWriter;

    public SecurityConfiguration(BillingJwtAuthenticationConverter jwtAuthenticationConverter,
                                 ServiceTokenAuthenticationFilter serviceTokenFilter,
                                 SecurityProblemWriter problemWriter) {
        this.jwtAuthenticationConverter = jwtAuthenticationConverter;
        this.serviceTokenFilter = serviceTokenFilter;
        this.problemWriter = problemWriter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/actuator/health/**",
                                "/actuator/info"
                        ).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().denyAll()
                )
                .addFilterBefore(serviceTokenFilter, BearerTokenAuthenticationFilter.class)
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint((req, res, ex) -> problemWriter.writeProblem(
                                req, res, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                                "Token no provisto, expirado o inválido"
                        ))
                        .accessDeniedHandler((req, res, ex) -> problemWriter.writeProblem(
                                req, res, HttpStatus.FORBIDDEN, "ACCESS_DENIED",
                                "No posee autorización ni permisos suficientes para acceder a este recurso"
                        ))
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, authEx) -> problemWriter.writeProblem(
                                req, res, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                                "Token no provisto, expirado o inválido"
                        ))
                        .accessDeniedHandler((req, res, deniedEx) -> problemWriter.writeProblem(
                                req, res, HttpStatus.FORBIDDEN, "ACCESS_DENIED",
                                "No posee autorización ni permisos suficientes para acceder a este recurso"
                        ))
                )
                .build();
    }
}
