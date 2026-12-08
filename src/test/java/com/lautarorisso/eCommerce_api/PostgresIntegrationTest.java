package com.lautarorisso.eCommerce_api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Runs the real Flyway migrations against PostgreSQL (ddl-auto=validate checks that the schema
 * matches the entities) and covers behaviour that H2 and mocks cannot: partial unique indexes
 * with soft delete, optimistic locking under concurrency and soft-deleted product references.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    "JWT_SECRET=${random.value}${random.value}",
    "DB_PASSWORD=${random.value}"
})
@AutoConfigureMockMvc
class PostgresIntegrationTest {

  @Container
  @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

  private static String adminToken;

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.UserRepository userRepository;

  @Autowired
  private com.lautarorisso.eCommerce_api.repository.CartRepository cartRepository;

  @Autowired
  private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

  private String createAdminAndLogin() throws Exception {
    String email = "test-admin-" + java.util.UUID.randomUUID() + "@example.com";
    String password = java.util.UUID.randomUUID().toString();
    var admin = userRepository.save(new com.lautarorisso.eCommerce_api.model.UserEntity(
        "admin-" + email.substring(11, 19), email, passwordEncoder.encode(password),
        com.lautarorisso.eCommerce_api.enums.Role.ADMIN));
    cartRepository.save(new com.lautarorisso.eCommerce_api.model.CartEntity(admin));
    return login(email, password);
  }

  private String body(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
    return actions.andReturn().getResponse().getContentAsString();
  }

  private long firstLong(String json, String key) {
    String search = "\"" + key + "\":";
    int start = json.indexOf(search) + search.length();
    int end = start;
    while (end < json.length() && Character.isDigit(json.charAt(end))) {
      end++;
    }
    return Long.parseLong(json.substring(start, end));
  }

  private String login(String email, String password) throws Exception {
    String json = body(mockMvc.perform(post("/api/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
        .andExpect(status().isOk()));
    return json.split("\"token\":\"")[1].split("\"")[0];
  }

  private synchronized String adminToken() throws Exception {
    if (adminToken == null) {
      adminToken = createAdminAndLogin();
    }
    return adminToken;
  }

  private long createUser(String email) throws Exception {
    return firstLong(body(mockMvc.perform(post("/api/users")
        .header("Authorization", "Bearer " + adminToken())
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"username\":\"tester\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"USER\"}"
            .formatted(email)))
        .andExpect(status().isCreated())), "id");
  }

  private long createProduct(String name, int stock) throws Exception {
    long categoryId = firstLong(body(mockMvc.perform(get("/api/categories")).andExpect(status().isOk())), "id");
    return firstLong(body(mockMvc.perform(post("/api/products")
        .header("Authorization", "Bearer " + adminToken())
        .contentType(MediaType.APPLICATION_JSON)
        .content(("{\"name\":\"%s\",\"description\":\"Test product\",\"unitPrice\":10.00,"
            + "\"stock\":%d,\"categoryId\":%d}").formatted(name, stock, categoryId)))
        .andExpect(status().isCreated())), "id");
  }

  private long cartIdOf(long userId, String token) throws Exception {
    return firstLong(body(mockMvc.perform(get("/api/carts/user/" + userId)
        .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())), "id");
  }

  private void addToCart(long cartId, long productId, String token) throws Exception {
    mockMvc.perform(post("/api/carts/" + cartId + "/items")
        .header("Authorization", "Bearer " + token)
        .param("productId", String.valueOf(productId))
        .param("quantity", "1"))
        .andExpect(status().isCreated());
  }

  @Test
  @DisplayName("Two users ordering the last unit: exactly one order succeeds and stock never goes negative")
  void concurrentOrdersForLastUnit_onlyOneSucceeds() throws Exception {
    long productId = createProduct("Last unit " + System.nanoTime(), 1);

    String emailA = "ua-" + System.nanoTime() + "@example.com";
    String emailB = "ub-" + System.nanoTime() + "@example.com";
    long idA = createUser(emailA);
    long idB = createUser(emailB);
    String tokenA = login(emailA, "password123");
    String tokenB = login(emailB, "password123");
    long cartA = cartIdOf(idA, tokenA);
    long cartB = cartIdOf(idB, tokenB);
    addToCart(cartA, productId, tokenA);
    addToCart(cartB, productId, tokenB);

    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    List<Future<Integer>> results = new ArrayList<>();
    for (String[] attempt : new String[][] { { String.valueOf(cartA), tokenA }, { String.valueOf(cartB), tokenB } }) {
      results.add(executor.submit(() -> {
        start.await();
        return mockMvc.perform(post("/api/orders")
            .header("Authorization", "Bearer " + attempt[1])
            .param("cartId", attempt[0]).contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\"Calle Falsa 123, CABA\"}"))
            .andReturn().getResponse().getStatus();
      }));
    }
    start.countDown();
    int created = 0;
    int conflicts = 0;
    for (Future<Integer> result : results) {
      int statusCode = result.get();
      if (statusCode == 201) {
        created++;
      } else if (statusCode == 409) {
        conflicts++;
      }
    }
    executor.shutdown();

    assertEquals(1, created, "exactly one order should be created");
    assertEquals(1, conflicts, "the other order should be rejected with 409");
    mockMvc.perform(get("/api/products/" + productId))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stock").value(0));
  }

  @Test
  @DisplayName("A deleted user's email can be reused, and restoring the old user then conflicts")
  void softDeletedEmail_canBeReused_andRestoreConflicts() throws Exception {
    String email = "reuse-" + System.nanoTime() + "@example.com";
    long oldId = createUser(email);

    mockMvc.perform(delete("/api/users/" + oldId)
        .header("Authorization", "Bearer " + adminToken()))
        .andExpect(status().isNoContent());

    createUser(email);

    mockMvc.perform(patch("/api/users/" + oldId + "/restore")
        .header("Authorization", "Bearer " + adminToken()))
        .andExpect(status().isConflict());
  }

  @Test
  @DisplayName("A cancelled order stays readable after its product is soft deleted")
  void cancelledOrder_staysReadable_afterProductDeletion() throws Exception {
    String productName = "Discontinued " + System.nanoTime();
    long productId = createProduct(productName, 5);
    String email = "buyer-" + System.nanoTime() + "@example.com";
    long userId = createUser(email);
    String token = login(email, "password123");
    long cartId = cartIdOf(userId, token);
    addToCart(cartId, productId, token);

    long orderId = firstLong(body(mockMvc.perform(post("/api/orders")
        .header("Authorization", "Bearer " + token)
        .param("cartId", String.valueOf(cartId).contentType(MediaType.APPLICATION_JSON).content("{\"shippingAddress\":\"Calle Falsa 123, CABA\"}")))
        .andExpect(status().isCreated())), "id");

    mockMvc.perform(patch("/api/orders/" + orderId + "/cancel")
        .header("Authorization", "Bearer " + token))
        .andExpect(status().isNoContent());

    mockMvc.perform(delete("/api/products/" + productId)
        .header("Authorization", "Bearer " + adminToken()))
        .andExpect(status().isNoContent());

    mockMvc.perform(get("/api/orders/" + orderId)
        .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].productName").value(productName));

    mockMvc.perform(get("/api/orders")
        .header("Authorization", "Bearer " + adminToken()))
        .andExpect(status().isOk());
  }
}
