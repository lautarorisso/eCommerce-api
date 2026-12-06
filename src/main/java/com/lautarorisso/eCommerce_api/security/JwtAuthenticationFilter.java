package com.lautarorisso.eCommerce_api.security;

import java.io.IOException;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

  private final JwtService jwtService;
  private final CustomUserDetailsService userDetailsService;

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String header = request.getHeader("Authorization");
    if (header == null || !header.startsWith("Bearer ")) {
      chain.doFilter(request, response);
      return;
    }
    String token = header.substring(7);
    Claims claims;
    try {
      claims = jwtService.getClaims(token);
    } catch (JwtException e) {
      log.warn("Invalid JWT token: {}", e.getMessage());
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setContentType("application/json");
      response.getWriter().write("{\"error\":\"Invalid or expired token\"}");
      return;
    }
    String email = claims.getSubject();
    Long userId = claims.get("userId", Long.class);
    String role = claims.get("role", String.class);
    if (email == null || userId == null || role == null) {
      log.warn("JWT token missing required claims");
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setContentType("application/json");
      response.getWriter().write("{\"error\":\"Invalid token: missing claims\"}");
      return;
    }
    UserDetails userDetails;
    try {
      userDetails = userDetailsService.loadUserByUsername(email);
    } catch (UsernameNotFoundException e) {
      log.warn("JWT token for a user that no longer exists");
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setContentType("application/json");
      response.getWriter().write("{\"error\":\"Invalid or expired token\"}");
      return;
    }

    String currentRole = userDetails.getAuthorities().iterator().next().getAuthority().replaceFirst("^ROLE_", "");
    var authentication = new UsernamePasswordAuthenticationToken(email, null, userDetails.getAuthorities());
    authentication.setDetails(new CurrentUser(userId, email, currentRole));
    SecurityContextHolder.getContext().setAuthentication(authentication);
    chain.doFilter(request, response);
  }
}
