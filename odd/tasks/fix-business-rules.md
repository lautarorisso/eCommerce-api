## eCommerce API — Mitigación de reglas de negocio y soft delete

### Specs

S1 (README): "No stock reservation between cart and payment — Stock is validated when adding items to the cart and when creating an order, but it is only actually deducted when the order is paid (`payOrder`). Between order creation and payment, other users could purchase the same stock."
S2 (README): "Cancel only available for PENDING orders — Orders can only be cancelled while in PENDING status, before payment and stock deduction. Once paid, the order must follow the full lifecycle (shipped → delivered). This is a direct consequence of the stock deduction model above."
S3 (README): "Hard deletes — Users, products, and categories are physically deleted from the database rather than soft-deleted. This is appropriate for a portfolio project where historical data retention is not a requirement."
S4 (Identificación adicional): CartItemEntity guarda `unitPrice` snapshot al añadir al carrito, pero `createOrder()` no revalida contra el precio actual del producto al crear la orden.
S5 (Identificación adicional): `deleteProduct()` valida `existsByProductIdAndActiveCart` (solo carritos activos) y `existsByProductId` (todas las órdenes incluidas CANCELLED). Hueco: productos en carritos ABANDONED se pueden borrar; productos en órdenes CANCELLED también se bloquean.
S6 (Identificación adicional): `cancelOrder()` no restaura stock (porque nunca se descontó en createOrder, pero si se cambia la lógica esto se rompe).
S7 (Identificación adicional): `deleteUser()`, `deleteCategory()`, `deleteProduct()` usan hard delete.

### Tasks

T1 — P0-1 / P1-4 — S2, S6 — DONE
T2 — P0-2 — S4 — DONE
T3 — P1-5 — S5 — DONE (ver L6)
T4 — P1-2 / P12 / P1-5 — S3, S7 — DONE (endpoints PATCH .../restore para users, products y categories; ver L5)
T5 — P1-6 — DONE
T6 — P1-7 — DONE (sin email de recordatorio)
T7 — P0-3 — DONE
T8 — P11 — DONE

### Log

L1: Usuario pide revisar el proyecto y explicar qué hace (respuesta dada)
L2: Usuario pide identificar limitaciones adicionales en reglas de negocio (respuesta dada con 10 puntos)
L3: Usuario pide plan completo de mitigación + tests primero + archivo ODD. Decisiones: soft delete para P1-5/P12; carrito @OneToOne se mantiene; carrito abandonado: solo endpoint de recover (no email).
L4: Implementación T1-T8 completada con tests primero (RED observado como fallo de compilación de tests; GREEN final `./mvnw test` → 90 tests, 0 failures, BUILD SUCCESS). Correcciones de rumbo durante T3/T4: `@SQLRestriction` en lugar de `@Where` (Hibernate 6+), se añadió `existsByProductId` a CartItemRepository, los tests de borrado se migraron de `delete/deleteById` a `save`. T5: shippingAddress/trackingNumber se cargan al enviar (markAsShipped) y se persisten paidAt/shippedAt. T6: recoverCart valida acceso y rechaza carrito ya ACTIVE. T7: límites por endpoint vía rate.limit.* con defaults (login 5/60s). T8: IllegalStateException → 409. T4 quedó sin endpoint de restore (no estaba en el alcance acordado).

L5: Revisión posterior del código: T1-T8 verificadas contra la implementación. Corrección de L4: los endpoints de restore sí existen (users, products, categories). README sincronizado (sección de reglas de negocio, endpoints de soft delete/restore). Pendiente de verificación: `./mvnw test` no pudo ejecutarse en esta revisión (sin acceso a Maven Central).
L6: Cierre del segundo hueco de S5: `deleteProduct` ya no se bloquea por órdenes CANCELLED (solo por carritos y órdenes no canceladas). Para que esas órdenes sigan siendo legibles tras el soft delete, `OrderItemEntity.product` usa `@NotFound(IGNORE)` y el nombre del producto se guarda como snapshot (`productName`). Sin verificar con `./mvnw test` (sin acceso a Maven Central en esa sesión).
L7: Los límites de rate limit dejaron de ser configurables (`rate.limit.*` y `RATE_LIMIT_*` eliminadas); `RateLimitInterceptor` usa constantes (login/registro 5, órdenes/restock 10, ventana 60 s). Sin verificar con `./mvnw test`.
L8: Revisión de código: (1) registro público ya no acepta `role` (RegisterRequest, siempre USER); (2) rate limit usa la IP real (`server.forward-headers-strategy=native`, sin confiar en X-Forwarded-For) y limpia entradas vencidas; (3) violaciones de unicidad -> 409 y seeder tolera categorías borradas; (4) `OrderItemEntity` usa columna `product_id` de solo lectura (sin `@NotFound`, sin N+1); (5) handler conserva 404/405/415; (6) el filtro JWT valida usuario y rol contra la base; (7) el carrito refresca el precio al cambiar cantidades. Sin verificar con `./mvnw test`.
L9: Reglas de negocio: (1) borrar usuario elimina su carrito y ya no se bloquea por carrito activo (sí por órdenes o último admin); restaurar recrea el carrito; (2) borrar producto lo quita de todos los carritos (solo bloquean órdenes no canceladas); (3) las órdenes PENDING se cancelan solas a las 24 h y devuelven stock (`OrderExpirationTask`); (4) `GET /api/orders` para admin (todas) y usuarios (propias); (5) `ship` recibe JSON (`ShipOrderRequest`); (6) `createOrder` valida propiedad antes del estado del carrito; (7) `pay` documentado como simulado. Sin verificar con `./mvnw test`.
L10: Arquitectura/infra: (1) carritos y órdenes de otros usuarios consultados por ID devuelven 404 (no se filtra su existencia); (2) CORS configurable (`CORS_ALLOWED_ORIGINS`) y advertencia en el arranque si JWT/admin/DB usan los defaults públicos; (3) Flyway (V1 baseline, V2 columnas defensivas + índices únicos parciales por soft delete) con `ddl-auto=validate` fijo (se elimina la variable `DDL_AUTO`); (4) `PostgresIntegrationTest` con Testcontainers: concurrencia sobre la última unidad, reuso de email de usuario borrado, orden cancelada legible tras borrar el producto. Sin verificar localmente (no hay Maven ni Docker en esa sesión): el CI es la primera ejecución.
L11: Secretos obligatorios (`DB_PASSWORD`, `JWT_SECRET`) sin valores por defecto en compose y `.env.example`; sin admin por defecto (ni demo ni por env): se eliminan `ADMIN_EMAIL`/`ADMIN_PASSWORD`, el seed de admin e `InsecureDefaultsWarning`; los tests crean su propio admin con contraseña aleatoria; tests y CI generan secretos aleatorios en lugar de literales.

### Git branch

`fix/business-rules-soft-delete`