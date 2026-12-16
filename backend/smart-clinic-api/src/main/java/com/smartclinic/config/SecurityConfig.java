package com.smartclinic.config;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.identity.service.JwtAuthFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, JwtAuthFilter jwtFilter, com.smartclinic.integrations.ApiKeyFilter apiKeyFilter, ObjectMapper mapper,
                                    @org.springframework.beans.factory.annotation.Qualifier("corsConfigurationSource") CorsConfigurationSource cors) throws Exception {
        http
            // Stateless bearer tokens for API calls. The refresh cookie is SameSite=Strict and
            // path-scoped to /api/v1/auth, which is what protects /auth/refresh from CSRF.
            .csrf(c -> c.disable())
            .cors(c -> c.configurationSource(cors))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000))
                // A plain header writer: the permissions-policy DSL changed names across Spring Security 6.x/7.x.
                .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()")))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh",
                        "/api/v1/auth/logout", "/api/v1/auth/verify-email", "/api/v1/auth/forgot-password",
                        "/api/v1/auth/reset-password", "/api/v1/auth/mfa/verify", "/api/v1/payments/webhooks/**",
                        "/api/v1/invitations/preview", "/api/v1/public/**").permitAll()
                .requestMatchers("/ws", "/ws/**").permitAll() // authenticated on STOMP CONNECT (RealtimeAuthInterceptor)
                .requestMatchers("/actuator/prometheus").permitAll() // internal management port only in production (application-prod.yml)
                .requestMatchers("/actuator/health/**", "/api/v1/openapi/**", "/api/v1/docs/**",
                        "/swagger-ui/**").permitAll()
                .requestMatchers("/fhir/r4/metadata", "/api/v1/dicom/authorize", "/api/v1/auth/sso/**").permitAll()
                // Other systems, with an API key (ApiKeyFilter); staff sign-in tokens don't work here.
                .requestMatchers("/api/integration/**", "/fhir/**").hasRole("INTEGRATION")
                .anyRequest().authenticated())
            .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> {
                res.setStatus(HttpStatus.UNAUTHORIZED.value());
                res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                mapper.writeValue(res.getOutputStream(), ApiResponse.error(
                        ErrorCode.UNAUTHENTICATED.name(), "Sign in to continue.", null));
            }))
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(apiKeyFilter, com.smartclinic.identity.service.JwtAuthFilter.class);
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // Delegating encoder (bcrypt by default) keeps a prefix so the algorithm can be upgraded later.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties props) {
        var cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(props.security().allowedOrigins());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Organization-Id", "X-Clinic-Id", "X-Api-Key",
                "X-Request-Id", "Accept-Language"));
        cfg.setExposedHeaders(List.of("X-Request-Id"));
        cfg.setAllowCredentials(true);
        var src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/api/**", cfg);
        return src;
    }
}
