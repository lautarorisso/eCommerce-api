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
  private com.lautarorisso.eCommerce_api.security.JwtService jwtService;

  @Autowired
  private org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Autowired
  private com.lautarorisso.eCommerce_api.demo.DemoResetService demoResetService;

  @org.springframework.test.context.bean.override.mockito.MockitoBean
  private com.lautarorisso.eCommerce_api.payment.PaymentGateway paymentGateway;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.UserRepository userRepository;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.CartRepository cartRepository;

  @Autowired
  private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

  /** Creates a regular user straight in the database: avoids the register/login rate limits. */
  private String createUserToken(String username, String email) {
    var user = userRepository.save(new com.lautarorisso.eCommerce_api.model.UserEntity(
        username, email, passwordEncoder.encode(java.util.UUID.randomUUID().toString()),
        com.lautarorisso.eCommerce_api.enums.Role.USER));
    cartRepository.save(new com.lautarorisso.eCommerce_api.model.CartEntity(user));
    return jwtService.createToken(user.getId(), email, "USER");
  }

  private String createAdminAndLogin() throws Exception {
    String email = "test-admin-" + java.util.UUID.randomUUID() + "@example.com";
    String password = java.util.UUID.randomUUID().toString();
    var admin = userRepository.save(new com.lautarorisso.eCommerce_api.model.UserEntity(
        "admin-" + email.substring(11, 19), email, passwordEncoder.encode(password),
        com.lautarorisso.eCommerce_api.enums.Role.ADMIN));
    cartRepository.save(new com.lautarorisso.eCommerce_api.model.CartEntity(admin));
    return jwtService.createToken(admin.getId(), email, "ADMIN");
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
            .param("cartId", String.valueOf(cartId)).contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\"Calle Falsa 123, CABA\"}")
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
  @DisplayName("A stale token does not block public endpoints; protected ones answer 401 with the reason")
  void staleToken_publicStillWorks() throws Exception {
    mockMvc.perform(get("/api/products").header("Authorization", "Bearer not-a-token"))
        .andExpect(status().isOk());
    mockMvc.perform(get("/api/orders").header("Authorization", "Bearer not-a-token"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.detail").value("Invalid or expired token"));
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
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk());
    mockMvc.perform(post("/api/users")
            .header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"username\":\"evil\",\"email\":\"evil@example.com\",\"password\":\"password123\",\"role\":\"ADMIN\"}"))
        .andExpect(status().isForbidden());
  }

  private long createProduct(String adminToken, String name, int stock) throws Exception {
    String json = mockMvc.perform(post("/api/products")
            .header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{ \"name\": \"%s\", \"description\": \"d\", \"unitPrice\": 10.00, \"stock\": %d, \"categoryId\": 1 }"
                .formatted(name, stock)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return extractJsonLong(json, "id");
  }

  private long orderTwoOf(String userToken, long userId, long productId) throws Exception {
    String cart = mockMvc.perform(get("/api/carts/user/" + userId).header("Authorization", "Bearer " + userToken))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    long cartId = extractJsonLong(cart, "id");
    mockMvc.perform(post("/api/carts/" + cartId + "/items").header("Authorization", "Bearer " + userToken)
            .param("productId", String.valueOf(productId)).param("quantity", "2"))
        .andExpect(status().isCreated());
    String order = mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + userToken)
            .param("cartId", String.valueOf(cartId)).contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\"Calle Falsa 123, CABA\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.reservationExpiresAt").isNotEmpty())
        .andReturn().getResponse().getContentAsString();
    return extractJsonLong(order, "id");
  }

  @Test
  @DisplayName("Stock states + webhook: reserve on order, sell once on approved (even if repeated), release on rejected")
  void stockReservation_andWebhook_endToEnd() throws Exception {
    String adminToken = createAdminAndLogin();
    long productId = createProduct(adminToken, "ReservedMouse", 5);
    String userToken = createUserToken("payer", "payer@example.com");
    long userId = extractJsonLong(mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + userToken))
        .andReturn().getResponse().getContentAsString(), "id");

    long orderId = orderTwoOf(userToken, userId, productId);
    mockMvc.perform(get("/api/products/" + productId)).andExpect(jsonPath("$.stock").value(3));

    org.mockito.Mockito.when(paymentGateway.getPayment("900")).thenReturn(
        new com.lautarorisso.eCommerce_api.payment.PaymentGateway.GatewayPayment(
            "900", "approved", String.valueOf(orderId), new java.math.BigDecimal("20.00")));
    for (int i = 0; i < 2; i++) {
      mockMvc.perform(post("/api/payments/webhook").param("type", "payment").param("data.id", "900"))
          .andExpect(status().isOk());
    }
    mockMvc.perform(get("/api/orders/" + orderId).header("Authorization", "Bearer " + userToken))
        .andExpect(jsonPath("$.status").value("PAID"))
        .andExpect(jsonPath("$.paymentStatus").value("approved"));
    mockMvc.perform(get("/api/products/" + productId)).andExpect(jsonPath("$.stock").value(3));

    long secondOrder = orderTwoOf(userToken, userId, productId);
    mockMvc.perform(get("/api/products/" + productId)).andExpect(jsonPath("$.stock").value(1));
    org.mockito.Mockito.when(paymentGateway.getPayment("901")).thenReturn(
        new com.lautarorisso.eCommerce_api.payment.PaymentGateway.GatewayPayment(
            "901", "rejected", String.valueOf(secondOrder), new java.math.BigDecimal("20.00")));
    for (int i = 0; i < 2; i++) {
      mockMvc.perform(post("/api/payments/webhook").param("type", "payment").param("data.id", "901"))
          .andExpect(status().isOk());
    }
    mockMvc.perform(get("/api/orders/" + secondOrder).header("Authorization", "Bearer " + userToken))
        .andExpect(jsonPath("$.status").value("CANCELLED"));
    mockMvc.perform(get("/api/products/" + productId)).andExpect(jsonPath("$.stock").value(3));
  }

  @Test
  @DisplayName("Admin metrics reflect paid orders and are forbidden to customers")
  void adminMetrics() throws Exception {
    String adminToken = createAdminAndLogin();
    long productId = createProduct(adminToken, "MetricsMouse", 5);
    String userToken = createUserToken("buyer", "buyer@example.com");
    long userId = extractJsonLong(mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + userToken))
        .andReturn().getResponse().getContentAsString(), "id");
    long orderId = orderTwoOf(userToken, userId, productId);
    org.mockito.Mockito.when(paymentGateway.getPayment("950")).thenReturn(
        new com.lautarorisso.eCommerce_api.payment.PaymentGateway.GatewayPayment(
            "950", "approved", String.valueOf(orderId), new java.math.BigDecimal("20.00")));
    mockMvc.perform(post("/api/payments/webhook").param("type", "payment").param("data.id", "950"))
        .andExpect(status().isOk());

    mockMvc.perform(get("/api/admin/metrics").header("Authorization", "Bearer " + userToken))
        .andExpect(status().isForbidden());
    mockMvc.perform(get("/api/admin/metrics").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paidOrders").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
        .andExpect(jsonPath("$.revenue").value(org.hamcrest.Matchers.greaterThanOrEqualTo(20.0)))
        .andExpect(jsonPath("$.ordersByStatus.PAID.orders").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
        .andExpect(jsonPath("$.topProducts").isArray())
        .andExpect(jsonPath("$.stock.sold").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)));
  }

  private double revenue(String adminToken) throws Exception {
    String body = mockMvc.perform(get("/api/admin/metrics").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return ((Number) com.jayway.jsonpath.JsonPath.read(body, "$.revenue")).doubleValue();
  }

  @Test
  @DisplayName("The profile keeps the shipping address: it can be edited, and the address of an order becomes the default")
  void shippingAddress_profileDefault() throws Exception {
    String adminToken = createAdminAndLogin();
    long productId = createProduct(adminToken, "AddressMouse", 5);
    String userToken = createUserToken("addressed", "addressed@example.com");
    String auth = "Bearer " + userToken;
    mockMvc.perform(get("/api/users/me/address").header("Authorization", auth))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shippingAddress").value(org.hamcrest.Matchers.nullValue()));
    mockMvc.perform(put("/api/users/me/address").header("Authorization", auth)
            .contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\"   \"}"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(put("/api/users/me/address").header("Authorization", auth)
            .contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\" Mitre 10, Rosario \"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.shippingAddress").value("Mitre 10, Rosario"));
    long userId = extractJsonLong(mockMvc.perform(get("/api/users/me").header("Authorization", auth))
        .andReturn().getResponse().getContentAsString(), "id");
    orderTwoOf(userToken, userId, productId);
    mockMvc.perform(get("/api/users/me/address").header("Authorization", auth))
        .andExpect(jsonPath("$.shippingAddress").value("Calle Falsa 123, CABA"));
    // Not part of the admin-only user management: no token, no address.
    mockMvc.perform(get("/api/users/me/address")).andExpect(status().isUnauthorized());
  }

  @Test
  @DisplayName("Return: a refund during the return leaves revenue; receiving still refunds (idempotent) and restocks")
  void returnFlow_refundDuringReturn_andReceive() throws Exception {
    String adminToken = createAdminAndLogin();
    long productId = createProduct(adminToken, "ReturnedMouse", 5);
    String userToken = createUserToken("returner", "returner@example.com");
    long userId = extractJsonLong(mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + userToken))
        .andReturn().getResponse().getContentAsString(), "id");
    long orderId = orderTwoOf(userToken, userId, productId);
    org.mockito.Mockito.when(paymentGateway.getPayment("961")).thenReturn(
        new com.lautarorisso.eCommerce_api.payment.PaymentGateway.GatewayPayment(
            "961", "approved", String.valueOf(orderId), new java.math.BigDecimal("20.00")));
    mockMvc.perform(post("/api/payments/webhook").param("type", "payment").param("data.id", "961"))
        .andExpect(status().isOk());
    mockMvc.perform(patch("/api/orders/" + orderId + "/ship").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trackingNumber").value(org.hamcrest.Matchers.startsWith("MOS-")))
        .andExpect(jsonPath("$.shippingAddress").value("Calle Falsa 123, CABA"));
    mockMvc.perform(patch("/api/orders/" + orderId + "/deliver").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().is2xxSuccessful());
    mockMvc.perform(post("/api/orders/" + orderId + "/return").header("Authorization", "Bearer " + userToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"DAMAGED\",\"comment\":\"Roto\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RETURN_REQUESTED"));
    double before = revenue(adminToken);

    // The wallet reports the payment refunded while the return is open (RETURN_REQUESTED).
    org.mockito.Mockito.when(paymentGateway.getPayment("961")).thenReturn(
        new com.lautarorisso.eCommerce_api.payment.PaymentGateway.GatewayPayment(
            "961", "refunded", String.valueOf(orderId), new java.math.BigDecimal("20.00")));
    mockMvc.perform(post("/api/payments/webhook").param("type", "payment").param("data.id", "961"))
        .andExpect(status().isOk());
    org.junit.jupiter.api.Assertions.assertEquals(before - 20.0, revenue(adminToken), 0.001);

    mockMvc.perform(patch("/api/admin/orders/" + orderId + "/return/approve").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RETURN_APPROVED"));
    org.junit.jupiter.api.Assertions.assertEquals(before - 20.0, revenue(adminToken), 0.001);

    mockMvc.perform(patch("/api/admin/orders/" + orderId + "/return/receive").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("RETURNED"));
    org.mockito.Mockito.verify(paymentGateway).refund("961");
    mockMvc.perform(get("/api/products/" + productId)).andExpect(jsonPath("$.stock").value(5));
    org.junit.jupiter.api.Assertions.assertEquals(before - 20.0, revenue(adminToken), 0.001);
  }

  @Test
  @DisplayName("Reset removes orders, extra users and products, and restores the catalog stock")
  void demoReset_restoresInitialState() throws Exception {
    String adminToken = createAdminAndLogin();
    long extra = createProduct(adminToken, "ResetExtraProduct", 5);
    String userToken = createUserToken("temp", "temp@example.com");
    long userId = extractJsonLong(mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + userToken))
        .andReturn().getResponse().getContentAsString(), "id");
    orderTwoOf(userToken, userId, extra);
    jdbc.update("UPDATE products SET stock = 1, sold_stock = 9 WHERE name = 'Parlante Bluetooth'");

    demoResetService.reset();

    org.junit.jupiter.api.Assertions.assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE name = 'ResetExtraProduct'", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = 'temp@example.com'", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(30, jdbc.queryForObject("SELECT COUNT(*) FROM products", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(50, jdbc.queryForObject("SELECT stock FROM products WHERE name = 'Parlante Bluetooth'", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(0, jdbc.queryForObject("SELECT sold_stock FROM products WHERE name = 'Parlante Bluetooth'", Integer.class));
    mockMvc.perform(post("/api/auth/demo-login")).andExpect(status().isOk());
  }

  @Test
  @DisplayName("Demo login - every customer login is a separate visitor with its own cart")
  void demoLogin_customersAreIsolated() throws Exception {
    String first = mockMvc.perform(post("/api/auth/demo-login")).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    String second = mockMvc.perform(post("/api/auth/demo-login")).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();
    long firstId = extractJsonLong(first, "userId");
    long secondId = extractJsonLong(second, "userId");
    org.junit.jupiter.api.Assertions.assertNotEquals(firstId, secondId);

    String firstToken = first.split("\"token\":\"")[1].split("\"")[0];
    mockMvc.perform(get("/api/carts/user/" + firstId).header("Authorization", "Bearer " + firstToken))
        .andExpect(status().isOk());
    // A visitor cannot read another visitor's cart.
    mockMvc.perform(get("/api/carts/user/" + secondId).header("Authorization", "Bearer " + firstToken))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Reset survives visitors deleting, re-creating and renaming catalog products and categories")
  void demoReset_survivesVisitorChanges() throws Exception {
    String adminToken = createAdminAndLogin();
    long speaker = jdbc.queryForObject("SELECT id FROM products WHERE demo_key = 'parlante-bluetooth'", Long.class);
    long keyboard = jdbc.queryForObject("SELECT id FROM products WHERE demo_key = 'teclado-mecanico-75-switches-red'", Long.class);
    long ropa = jdbc.queryForObject("SELECT id FROM categories WHERE demo_key = 'ropa'", Long.class);

    // Delete a catalog product and publish a new one with the same name.
    mockMvc.perform(delete("/api/products/" + speaker).header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isNoContent());
    createProduct(adminToken, "Parlante Bluetooth", 3);
    // Rename another one, and a category, and add a category of their own.
    mockMvc.perform(patch("/api/products/" + keyboard).header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Cualquier cosa\"}"))
        .andExpect(status().isOk());
    mockMvc.perform(patch("/api/categories/" + ropa).header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Otra cosa\"}"))
        .andExpect(status().isOk());
    mockMvc.perform(post("/api/categories").header("Authorization", "Bearer " + adminToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Categoria visitante\"}"))
        .andExpect(status().isCreated());

    demoResetService.reset();

    org.junit.jupiter.api.Assertions.assertEquals(30, jdbc.queryForObject("SELECT COUNT(*) FROM products", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(8, jdbc.queryForObject("SELECT COUNT(*) FROM categories", Integer.class));
    org.junit.jupiter.api.Assertions.assertEquals(speaker, jdbc.queryForObject(
        "SELECT id FROM products WHERE name = 'Parlante Bluetooth' AND deleted_at IS NULL", Long.class));
    org.junit.jupiter.api.Assertions.assertEquals("Teclado mecánico 75% - switches Red", jdbc.queryForObject(
        "SELECT name FROM products WHERE id = ?", String.class, keyboard));
    org.junit.jupiter.api.Assertions.assertEquals("Ropa", jdbc.queryForObject(
        "SELECT name FROM categories WHERE id = ?", String.class, ropa));
    // A second reset in a row must also work.
    demoResetService.reset();
  }

  @Test
  @DisplayName("Scalar is served at /scalar and the OpenAPI document carries problem+json examples")
  void scalar_andOpenApiExamples() throws Exception {
    mockMvc.perform(get("/scalar")).andExpect(status().isOk())
        .andExpect(forwardedUrl("/scalar/index.html"));
    mockMvc.perform(get("/scalar/index.html")).andExpect(status().isOk())
        .andExpect(content().string(org.hamcrest.Matchers.containsString("demo-login")));

    String apiDocs = mockMvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.components.schemas.Problem").exists())
        .andExpect(jsonPath("$.paths['/api/products/{productId}'].get.responses['404'].content['application/problem+json'].example.status").value(404))
        .andExpect(jsonPath("$.paths['/api/orders'].post.responses['401'].content['application/problem+json'].example.status").value(401))
        .andExpect(jsonPath("$.paths['/api/auth/demo-login']").exists())
        .andExpect(jsonPath("$.paths['/api/payments/webhook']").exists())
        .andExpect(jsonPath("$.paths['/api/admin/metrics']").exists())
        .andReturn().getResponse().getContentAsString();

    // CI turns this document into the public Postman collection (scripts/generate-postman.mjs).
    java.nio.file.Files.createDirectories(java.nio.file.Path.of("target"));
    java.nio.file.Files.writeString(java.nio.file.Path.of("target", "openapi.json"), apiDocs);
  }
}
