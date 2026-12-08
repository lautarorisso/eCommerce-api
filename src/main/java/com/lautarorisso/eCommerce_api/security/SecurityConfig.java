package com.lautarorisso.eCommerce_api.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.lautarorisso.eCommerce_api.demo.DemoRestrictionFilter;
import com.lautarorisso.eCommerce_api.exceptions.Problems;

import lombok.RequiredArgsConstructor;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

  private final JwtAuthenticationFilter jwtFilter;
  private final RateLimitInterceptor rateLimitInterceptor;

  @Value("${demo.enabled:false}")
  private boolean demoEnabled;

  @Value("${cors.allowed-origins}")
  private List<String> allowedOrigins;

  @Bean
  public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    return http
        .cors(cors -> cors.configurationSource(corsConfigurationSource()))
        .csrf(csrf -> csrf.disable())
        .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth
            .requestMatchers("/api/auth/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/config").permitAll()
            .requestMatchers("/health", "/health/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/", "/index.html", "/_astro/**", "/img/**", "/favicon.svg").permitAll()
            .requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll()
            .requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/scalar", "/scalar/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
            .requestMatchers(HttpMethod.GET, "/api/categories/**").permitAll()
            .requestMatchers("/api/admin/**").hasRole("ADMIN")
            .requestMatchers("/api/users/me", "/api/users/me/address").authenticated()
            .requestMatchers("/api/users/**").hasRole("ADMIN")
            .requestMatchers("/api/products/**").hasRole("ADMIN")
            .requestMatchers("/api/categories/**").hasRole("ADMIN")
            .requestMatchers("/api/carts/**").authenticated()
            .requestMatchers("/api/orders/**").authenticated()
            .anyRequest().authenticated())
        .exceptionHandling(ex -> ex
            .authenticationEntryPoint((req, res, e) -> Problems.write(req, res, HttpStatus.UNAUTHORIZED,
                req.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE) instanceof String reason
                    ? reason : "Authentication is required"))
            .accessDeniedHandler((req, res, e) -> Problems.write(req, res, HttpStatus.FORBIDDEN, "Access denied")))
        .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
        .addFilterAfter(new DemoRestrictionFilter(demoEnabled), JwtAuthenticationFilter.class)
        .addFilterBefore(rateLimitInterceptor, JwtAuthenticationFilter.class)
        .build();
  }

  @Bean
  public CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration config = new CorsConfiguration();
    config.setAllowedOrigins(allowedOrigins);
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
    config.setAllowedHeaders(List.of("*"));
    config.setAllowCredentials(true);
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", config);
    return source;
  }

  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
    return config.getAuthenticationManager();
  }
}
