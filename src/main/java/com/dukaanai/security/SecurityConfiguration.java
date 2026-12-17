package com.dukaanai.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            SessionService sessionService) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/api/v1/auth/login",
                                "/api/v1/auth/phone/login",
                                "/api/v1/auth/otp/request",
                                "/api/v1/auth/otp/verify",
                                "/api/v1/auth/password/reset",
                                "/api/v1/auth/password/reset/request",
                                "/api/v1/businesses/register",
                                "/api/v1",
                                "/actuator/health",
                                "/actuator/health/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit/**")
                        .hasAnyRole("OWNER", "ADMIN", "AUDITOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounting/**", "/api/v1/expenses/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "ACCOUNTANT", "AUDITOR")
                        .requestMatchers(HttpMethod.GET, "/api/v1/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT", "AUDITOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "CASHIER", "INVENTORY", "ACCOUNTANT", "AUDITOR")
                        .requestMatchers(
                                HttpMethod.POST, "/api/v1/products/**", "/api/v1/categories/**", "/api/v1/units/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "INVENTORY")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/products/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "INVENTORY")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/products/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "INVENTORY")
                        .requestMatchers(HttpMethod.POST, "/api/v1/parties/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "CASHIER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/parties/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/parties/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/sales/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "CASHIER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/purchases/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/inventory/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "INVENTORY")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/receipts")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "CASHIER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/outgoing")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/expenses/**")
                        .hasAnyRole("OWNER", "ADMIN", "MANAGER", "ACCOUNTANT")
                        .anyRequest()
                        .authenticated())
                .addFilterBefore(
                        new BearerTokenAuthenticationFilter(sessionService),
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
