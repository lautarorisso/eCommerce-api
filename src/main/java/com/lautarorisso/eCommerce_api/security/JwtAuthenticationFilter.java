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

  /**
   * Why the token was not accepted. The request goes on as anonymous, so public endpoints still work with a stale
   * token; protected ones answer 401 with this reason.
   */
  public static final String AUTH_ERROR_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".error";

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
      log.debug("Invalid JWT token: {}", e.getMessage());
      continueAnonymous(request, response, chain, "Invalid or expired token");
      return;
    }
    String email = claims.getSubject();
    Long userId = claims.get("userId", Long.class);
    String role = claims.get("role", String.class);
    if (email == null || userId == null || role == null) {
      log.warn("JWT token missing required claims");
      continueAnonymous(request, response, chain, "Invalid token: missing claims");
      return;
    }
    UserDetails userDetails;
    try {
      userDetails = userDetailsService.loadUserByUsername(email);
    } catch (UsernameNotFoundException e) {
      log.debug("JWT token for a user that no longer exists");
      continueAnonymous(request, response, chain, "Invalid or expired token");
      return;
    }

    String currentRole = userDetails.getAuthorities().iterator().next().getAuthority().replaceFirst("^ROLE_", "");
    var authentication = new UsernamePasswordAuthenticationToken(email, null, userDetails.getAuthorities());
    authentication.setDetails(new CurrentUser(userId, email, currentRole));
    SecurityContextHolder.getContext().setAuthentication(authentication);
    chain.doFilter(request, response);
  }

  private void continueAnonymous(HttpServletRequest request, HttpServletResponse response, FilterChain chain,
      String reason) throws ServletException, IOException {
    SecurityContextHolder.clearContext();
    request.setAttribute(AUTH_ERROR_ATTRIBUTE, reason);
    chain.doFilter(request, response);
  }
}
