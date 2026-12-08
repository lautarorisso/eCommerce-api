package com.lautarorisso.eCommerce_api.demo;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.lautarorisso.eCommerce_api.dto.response.AuthResponse;
import com.lautarorisso.eCommerce_api.enums.Role;
import com.lautarorisso.eCommerce_api.model.CartEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.repository.CartRepository;
import com.lautarorisso.eCommerce_api.repository.UserRepository;
import com.lautarorisso.eCommerce_api.security.JwtService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DemoAuthService {

  private final UserRepository userRepository;
  private final CartRepository cartRepository;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;

  @Value("${demo.enabled:false}")
  private boolean demoEnabled;

  /**
   * ADMIN returns the shared demo admin. CUSTOMER creates a fresh visitor with its own empty cart, so
   * two people trying the demo at the same time never share a cart or orders. The reset removes visitors.
   */
  @Transactional
  public AuthResponse demoLogin(DemoRole role) {
    if (!demoEnabled) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Demo mode is disabled");
    }
    UserEntity user = role == DemoRole.ADMIN
        ? userRepository.findByEmail(DemoAccounts.ADMIN_EMAIL)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Demo data is being restored, try again"))
        : createVisitor();
    String token = jwtService.createToken(user.getId(), user.getEmail(), user.getRole().name());
    return new AuthResponse(token, user.getId(), user.getEmail(), user.getRole().name());
  }

  private UserEntity createVisitor() {
    String id = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    // No known password: the only way in is this endpoint.
    UserEntity visitor = new UserEntity("visitante-" + id,
        "visitante-" + id + "@" + DemoAccounts.VISITOR_EMAIL_DOMAIN,
        passwordEncoder.encode(UUID.randomUUID().toString()), Role.USER);
    visitor.changeShippingAddress(DemoAccounts.VISITOR_ADDRESS);
    userRepository.save(visitor);
    cartRepository.save(new CartEntity(visitor));
    return visitor;
  }
}
