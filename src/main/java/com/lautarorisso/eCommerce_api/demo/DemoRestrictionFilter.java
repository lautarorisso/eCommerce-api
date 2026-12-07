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
 * The public demo admin can manage the catalog, shipping and metrics, but it cannot touch users
 * (create, edit, delete or restore), so nobody can lock out the demo accounts or mint new admins.
 */
public class DemoRestrictionFilter extends OncePerRequestFilter {

  private final boolean demoEnabled;

  public DemoRestrictionFilter(boolean demoEnabled) {
    this.demoEnabled = demoEnabled;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (demoEnabled && isUserMutation(request) && isDemoAdmin()) {
      Problems.write(request, response, HttpStatus.FORBIDDEN,
          "The demo admin cannot create, modify or delete users");
      return;
    }
    chain.doFilter(request, response);
  }

  private boolean isUserMutation(HttpServletRequest request) {
    String uri = request.getRequestURI();
    boolean usersPath = "/api/users".equals(uri) || uri.startsWith("/api/users/");
    return usersPath && !"GET".equalsIgnoreCase(request.getMethod())
        && !"HEAD".equalsIgnoreCase(request.getMethod()) && !"OPTIONS".equalsIgnoreCase(request.getMethod());
  }

  private boolean isDemoAdmin() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getDetails() instanceof CurrentUser user
        && DemoAccounts.ADMIN_EMAIL.equals(user.email());
  }
}
