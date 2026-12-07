package com.lautarorisso.eCommerce_api.demo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.lautarorisso.eCommerce_api.dto.response.AuthResponse;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.repository.UserRepository;
import com.lautarorisso.eCommerce_api.security.JwtService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DemoAuthService {

  private final UserRepository userRepository;
  private final JwtService jwtService;

  @Value("${demo.enabled:false}")
  private boolean demoEnabled;

  @Transactional(readOnly = true)
  public AuthResponse demoLogin(DemoRole role) {
    if (!demoEnabled) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Demo mode is disabled");
    }
    String email = role == DemoRole.ADMIN ? DemoAccounts.ADMIN_EMAIL : DemoAccounts.CUSTOMER_EMAIL;
    UserEntity user = userRepository.findByEmail(email)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Demo data is being restored, try again"));
    String token = jwtService.createToken(user.getId(), user.getEmail(), user.getRole().name());
    return new AuthResponse(token, user.getId(), user.getEmail(), user.getRole().name());
  }
}
