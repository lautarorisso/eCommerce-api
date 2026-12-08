package com.lautarorisso.eCommerce_api.demo;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.lautarorisso.eCommerce_api.exceptions.Problems;
import com.lautarorisso.eCommerce_api.security.CurrentUser;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The public demo admin can manage the catalog, shipping and metrics, but it cannot read or touch users:
 * it would expose other visitors' data, and could lock out the demo account or mint new admins.
 */
public class DemoRestrictionFilter extends OncePerRequestFilter {

  private final boolean demoEnabled;

  public DemoRestrictionFilter(boolean demoEnabled) {
    this.demoEnabled = demoEnabled;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (demoEnabled && isUserManagement(request) && isDemoAdmin()) {
      Problems.write(request, response, HttpStatus.FORBIDDEN,
          "The demo admin cannot view or manage users");
      return;
    }
    chain.doFilter(request, response);
  }

  /** Everything under /api/users except the caller's own profile: the public admin must not see visitors. */
  private boolean isUserManagement(HttpServletRequest request) {
    String uri = request.getRequestURI();
    boolean usersPath = "/api/users".equals(uri) || uri.startsWith("/api/users/");
    return usersPath && !"/api/users/me".equals(uri) && !"/api/users/me/address".equals(uri) && !"OPTIONS".equalsIgnoreCase(request.getMethod());
  }

  private boolean isDemoAdmin() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getDetails() instanceof CurrentUser user
        && DemoAccounts.ADMIN_EMAIL.equals(user.email());
  }
}
