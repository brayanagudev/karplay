package com.karpay.ach.config;

import com.karpay.ach.security.JwtAuthenticationFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    private static final String[] PUBLIC_ENDPOINTS = {
            "/api/v1/auth/login",
            "/api/v1/webhooks/ach",
            "/ach/validate",
            "/actuator/health",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**"
    };

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .requestMatchers("/api/v1/validations/**").hasAnyRole("FINTECH", "ADMIN", "AUDITOR")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                // Without this, Spring Security's default handlers intercept 401/403 before they ever
                // reach GlobalExceptionHandler, so the client gets an empty/generic response instead
                // of our standard ErrorResponse JSON. Delegating to the MVC exception resolver routes
                // both cases through the same @RestControllerAdvice as everything else.
                .exceptionHandling(ex -> ex
                        .accessDeniedHandler(accessDeniedHandler(exceptionResolver))
                        .authenticationEntryPoint((request, response, authException) -> {
                            log.warn("Unauthenticated request to {} {}: {}",
                                    request.getMethod(), request.getRequestURI(), authException.getMessage());
                            exceptionResolver.resolveException(request, response, null, authException);
                        }));

        return http.build();
    }

    private AccessDeniedHandler accessDeniedHandler(HandlerExceptionResolver exceptionResolver) {
        return (request, response, accessDeniedException) -> {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            String principal = authentication != null ? String.valueOf(authentication.getPrincipal()) : "none";
            String authorities = authentication != null ? String.valueOf(authentication.getAuthorities()) : "none";
            log.warn("Access denied for {} {} - principal={}, authorities={}: {}",
                    request.getMethod(), request.getRequestURI(), principal, authorities, accessDeniedException.getMessage());
            exceptionResolver.resolveException(request, response, null, accessDeniedException);
        };
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                         PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }
}
