package com.lautarorisso.eCommerce_api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ECommerceApiIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.UserRepository userRepository;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.CartRepository cartRepository;

  @Autowired
  private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

  private String createAdminAndLogin() throws Exception {
    String email = "test-admin@example.com";
    String password = java.util.UUID.randomUUID().toString();
    var admin = userRepository.save(new com.lautarorisso.eCommerce_api.model.UserEntity(
        "test-admin", email, passwordEncoder.encode(password),
        com.lautarorisso.eCommerce_api.enums.Role.ADMIN));
    cartRepository.save(new com.lautarorisso.eCommerce_api.model.CartEntity(admin));
    return login(email, password);
  }

  private String login(String email, String password) throws Exception {
    var result = mockMvc.perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "email": "%s", "password": "%s" }
                """.formatted(email, password)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isNotEmpty())
        .andReturn();

    return result.getResponse().getContentAsString().split("\"token\":\"")[1].split("\"")[0];
  }

  private String registerAndLogin(String username, String email, String password) throws Exception {
    mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "username": "%s", "email": "%s", "password": "%s" }
                """.formatted(username, email, password)))
        .andExpect(status().isCreated());

    return login(email, password);
  }

  private long extractJsonLong(String json, String key) {
    String search = "\"" + key + "\":";
    int start = json.indexOf(search) + search.length();
    int end = start;
    while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
      end++;
    }
    return Long.parseLong(json.substring(start, end).trim());
  }

  @Test
  @DisplayName("Full flow: register -> login -> add to cart -> create order")
  void fullFlow_registerToAddToCartToCreateOrder() throws Exception {
    String adminToken = createAdminAndLogin();

    mockMvc.perform(post("/api/products")
            .header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "name": "TestMouse", "description": "A test mouse",
                  "unitPrice": 29.99, "stock": 100, "categoryId": 1 }
                """))
        .andExpect(status().isCreated());

    String userToken = registerAndLogin("testuser", "test@example.com", "password123");

    var meResult = mockMvc.perform(get("/api/users/me")
            .header("Authorization", "Bearer " + userToken)
            .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andReturn();

    long userId = extractJsonLong(meResult.getResponse().getContentAsString(), "id");

    var cartResult = mockMvc.perform(get("/api/carts/user/" + userId)
            .header("Authorization", "Bearer " + userToken)
            .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andReturn();

    long cartId = extractJsonLong(cartResult.getResponse().getContentAsString(), "id");

    mockMvc.perform(post("/api/carts/" + cartId + "/items")
            .header("Authorization", "Bearer " + userToken)
            .param("productId", "1")
            .param("quantity", "1")
            .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.items").isArray());

    mockMvc.perform(post("/api/orders")
            .header("Authorization", "Bearer " + userToken)
            .param("cartId", String.valueOf(cartId))
            .accept(MediaType.APPLICATION_JSON))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("PENDING"));
  }

  @Test
  @DisplayName("Register - a role sent in the body is ignored and the user cannot access admin endpoints")
  void register_withAdminRoleInBody_createsRegularUser() throws Exception {
    mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "username": "mallory", "email": "mallory@example.com", "password": "password123", "role": "ADMIN" }
                """))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("USER"));

    String token = login("mallory@example.com", "password123");

    mockMvc.perform(get("/api/users")
            .header("Authorization", "Bearer " + token))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Errors follow RFC 7807 (application/problem+json), including security errors")
  void errors_useProblemJson() throws Exception {
    mockMvc.perform(get("/api/orders"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.title").value("Unauthorized"))
        .andExpect(jsonPath("$.instance").value("/api/orders"));

    mockMvc.perform(post("/api/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.detail").value("Validation failed"))
        .andExpect(jsonPath("$.errors").isArray());
  }

  @Test
  @DisplayName("/health is public and reports UP")
  void health_isPublic() throws Exception {
    mockMvc.perform(get("/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  @Test
  @DisplayName("Demo login - returns a customer token by default and an admin token on request, no credentials needed")
  void demoLogin_returnsTokens() throws Exception {
    mockMvc.perform(post("/api/auth/demo-login"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isNotEmpty())
        .andExpect(jsonPath("$.role").value("USER"));

    String adminJson = mockMvc.perform(post("/api/auth/demo-login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"ADMIN\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("ADMIN"))
        .andReturn().getResponse().getContentAsString();
    String adminToken = adminJson.split("\"token\":\"")[1].split("\"")[0];

    mockMvc.perform(get("/api/products").param("size", "50"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(30)));

    mockMvc.perform(get("/api/users").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk());
    mockMvc.perform(post("/api/users")
            .header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"evil\",\"email\":\"evil@example.com\",\"password\":\"password123\",\"role\":\"ADMIN\"}"))
        .andExpect(status().isForbidden());
  }
}
