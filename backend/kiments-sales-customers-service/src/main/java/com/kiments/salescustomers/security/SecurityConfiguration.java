package com.kiments.salescustomers.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

    @org.springframework.beans.factory.annotation.Autowired private BillingCallbackFilter callbackFilter;
    private final SalesJwtAuthenticationConverter jwtAuthenticationConverter;
    private final SecurityProblemWriter problemWriter;

    public SecurityConfiguration(SalesJwtAuthenticationConverter jwtAuthenticationConverter, SecurityProblemWriter problemWriter) {
        this.jwtAuthenticationConverter = jwtAuthenticationConverter;
        this.problemWriter = problemWriter;
    }

    @Bean
    public org.springframework.boot.web.servlet.FilterRegistrationBean<BillingCallbackFilter> callbackRegistration(BillingCallbackFilter filter){
        var registration=new org.springframework.boot.web.servlet.FilterRegistrationBean<>(filter);registration.setEnabled(false);return registration;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/actuator/health/**",
                                "/actuator/info"
                        ).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint((request, response, authException) ->
                                problemWriter.writeProblem(
                                        request,
                                        response,
                                        HttpStatus.UNAUTHORIZED,
                                        "UNAUTHORIZED",
                                        "Token no provisto, expirado o con firma no válida"
                                )
                        )
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                problemWriter.writeProblem(
                                        request,
                                        response,
                                        HttpStatus.FORBIDDEN,
                                        "ACCESS_DENIED",
                                        "No posee autorización ni permisos suficientes para acceder a este recurso"
                                )
                        )
                );

        http.addFilterBefore(callbackFilter, org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class);
        return http.build();
    }
}
