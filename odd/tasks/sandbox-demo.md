## eCommerce API — Modo "sandbox" público de demostración

Fuente: pedido del usuario (2026-12-07). Reemplaza la idea anterior de "un único admin demo sembrado por DataSeeder" y el flujo de "promover usuario por SQL".

### Decisiones tomadas

- Rol devuelto por demo-login: CLIENTE y ADMIN. El admin demo es público, por eso queda acotado: no puede borrar usuarios ni cambiar credenciales/roles; solo opera sobre datos del sandbox, que se resetean.
- Mercado Pago: integración real contra el sandbox usando `MP_ACCESS_TOKEN` (token TEST- de una cuenta vendedora de prueba, lo provee el usuario por variable de entorno; es obligatorio, sin default). Probar end-to-end requiere ese token.
- Frontend: página mínima con HTML + CSS + JavaScript, construida con Astro (ultra minimalista). Además Scalar y colección Postman.
- Secretos reales (DB_PASSWORD, JWT_SECRET, MP_ACCESS_TOKEN, secreto de webhook) siguen siendo obligatorios por env, sin defaults (PR #7). Las credenciales demo NO son secretos: son públicas por diseño.
- Entrega por PRs separados, uno por etapa.

### Specs

S1 — Acceso sin fricción: `POST /auth/demo-login` público, sin email ni contraseña. Body/param indica el rol (`CUSTOMER` | `ADMIN`); devuelve JWT válido al instante. Botones "Login as customer / admin" en Scalar (y en el frontend).
S2 — Usuarios preconfigurados: al menos un cliente demo y un admin demo (limitado, ver decisiones), creados por el seeder con la base vacía y recreados tras el reset.
S3 — Catálogo realista: ~30 productos con variantes (talle/color, etc.) y categorías, para probar filtros, paginación y búsqueda de inmediato.
S4 — Carrito y reserva de stock: el stock se reserva al crear la orden/pasar al pago y se libera si expira o se cancela (hoy el stock se descuenta recién al pagar; esta spec cambia esa regla).
S4b — Estados de stock (decisión del usuario): por producto/variante se distinguen `disponible` (se puede vender ya), `reservado` (apartado por un pedido en curso o pendiente de pago) y `descontado` (pago confirmado o despachado). Invariante: disponible + reservado + descontado = stock físico inicial (salvo reposiciones).
  - La reserva tiene fecha de vencimiento: unos minutos para tarjeta/billetera, un tiempo mayor para transferencia. Si vence, el stock reservado vuelve a disponible (tarea programada + chequeo al consultar).
  - Revalidar stock justo antes de cobrar (al crear la preferencia/pago), dentro de la misma transacción y con bloqueo.
  - Liberar sin duplicar ni restar de más ante cancelaciones, expiraciones, pagos rechazados y webhooks repetidos: toda transición (reservar → liberar / reservar → descontar) es idempotente y se registra por orden (p. ej. flag/estado de reserva por ítem), de modo que un segundo intento no tiene efecto.
  - Pruebas obligatorias: doble webhook, cancelar tras expirar, pago aprobado tras expirar la reserva, concurrencia sobre el último ítem.
S5 — Pagos sandbox Mercado Pago: crear preferencia/checkout de prueba por orden; webhook que valida y actualiza el estado de la orden y descuenta/confirma stock; idempotente.
S6 — Documentación de pagos: tarjetas de prueba en el README para simular pago aprobado y pago rechazado, y cómo observar el webhook actualizando orden y stock.
S7 — Admin: con el token demo de admin se puede crear un producto, cambiar estado de envío y ver métricas básicas de venta (endpoint de métricas: ventas totales, cantidad de órdenes por estado, productos más vendidos).
S8 — Scalar con ejemplos de request y response cargados en cada endpoint (anotaciones OpenAPI).
S9 — Reset cada 6 horas (tarea programada): borra órdenes y carritos de prueba, restaura el stock inicial y el catálogo/usuarios demo.
S10 — Rate limiting (ya existe, revisar que cubra demo-login y checkout), manejo global de errores con respuestas RFC 7807 (`application/problem+json`) estandarizadas, y `/health` activo (Actuator) público.
S11 — Frontend ultra minimalista (Astro): login demo, catálogo con búsqueda/filtros/paginación, carrito, checkout.
S12 — Colección Postman pública y automática: generada desde el OpenAPI (en CI) y publicada como artefacto/archivo versionado, con variable de token demo.

### Tasks

T1 — S10 — RFC 7807 global (incl. 401/403/429 de filtros), /health en la raíz — IN PROGRESS (rama feat/problem-details-health)
T2 — S1, S2 — demo-login + usuarios demo — IN PROGRESS (rama feat/demo-login-catalog). Ruta real: POST /api/auth/demo-login (prefijo /api como el resto). Se activa con DEMO_MODE=true (default false en la app, true en .env.example/compose). Cuentas demo sin contraseña conocida (aleatoria): solo se entra por demo-login. Admin demo bloqueado en /api/users (mutaciones) por DemoRestrictionFilter.
T3 — S3 — catálogo de 30 productos — IN PROGRESS (misma rama). Decisión: las variantes (talle/color/switch) son productos separados; un modelo de variantes real queda como mejora futura.
T4 — S4, S4b — estados de stock disponible/reservado/descontado con vencimiento — IN PROGRESS (rama feat/stock-reservation-payments): products.stock = disponible + reserved_stock + sold_stock; orders.stock_status (NONE/RESERVED/COMMITTED/RELEASED) hace idempotentes release/commit; TTL 15 min tarjeta/billetera y 24 h transferencia; tarea cada minuto; migración V3 con backfill.
T5 — S5, S6 — Mercado Pago sandbox + webhook + docs de tarjetas — IN PROGRESS (misma rama): POST /api/orders/{id}/payment y POST /api/payments/webhook (lee el pago de MP, lock de fila, firma opcional, pago tardío => re-reserva o reembolso). Falta probar con un MP_ACCESS_TOKEN real (lo carga el usuario).
T6 — S7 — métricas de admin — IN PROGRESS (rama feat/admin-metrics-reset): GET /api/admin/metrics; crear producto y ship/deliver ya existían y el admin demo los puede usar.
T7 — S8 — ejemplos OpenAPI/Scalar — IN PROGRESS (rama feat/scalar-docs): Scalar servido en /scalar con botones de demo-login; ejemplos de errores problem+json en cada endpoint (OpenApiCustomizer) y ejemplos @Schema en DTOs. Pendiente por verificar a mano en un navegador: carga del CDN de Scalar y precarga del token.
T8 — S9 — reset cada 6 horas — IN PROGRESS (misma rama): DemoResetService + DemoResetTask (cron demo.reset-cron). Conserva los ids del catálogo.
T9 — S11 — frontend Astro — IN REVIEW (rama feat/frontend-astro): "Mostrador", página estática Astro (HTML + CSS + JS sin framework) servida por la API en `/` (Docker la construye en una etapa Node). Catálogo con búsqueda, categorías, rango de precio, solo con stock, orden y paginación; barra de stock disponible/reservado/vendido por producto; carrito con login demo automático; pedido con elección de tarjeta/transferencia y cuenta regresiva de la reserva; pago con Mercado Pago y retorno `?payment=`; panel admin (métricas, despacho, alta de producto); registro de requests. La API suma `reservedStock`/`soldStock` en ProductDto y `reservationSecondsLeft` en OrderDto (cuenta regresiva sin depender de zonas horarias). Sin package-lock (no se pudo instalar npm en el entorno): generarlo con `npm install`.
T10 — S12 — colección Postman automática — IN PROGRESS (rama feat/postman-collection): scripts/generate-postman.mjs (sin dependencias) convierte el OpenAPI exportado por el test a colección v2.1; el CI la sube como artifact y, en push a main, la publica en la rama `postman`. Pendiente: verificar la importación en Postman con el OpenAPI real.

### Log

L1: Usuario cambia de idea: producción pasa a ser un sandbox público con acceso instantáneo. Se registra la spec completa. El PR #7 (secretos obligatorios) se mergea solo con lo alineado a esta dirección.
L5: Usuario pide diseñar el frontend minimalista "que no parezca hecho con IA". Dirección elegida: gris frío + tinta azul, una sola familia (Schibsted Grotesk), catálogo en filas en vez de tarjetas, y la barra de estados de stock como elemento distintivo. Revisado con capturas (escritorio, carrito, pedidos, admin, móvil) sobre una maqueta con API simulada; no se pudo correr `astro build` localmente (sin acceso a npm), lo valida el CI.
L6: Cambios de la revisión del frontend: se quita el contador del carrito del encabezado (el panel del carrito ya está a la derecha) y se agrega un botón de modo oscuro que recuerda la elección (localStorage) y arranca con la preferencia del sistema. Catálogo demo y categorías pasan a español con precios en ARS (valores de ejemplo, no de mercado). Las bases ya creadas conservan los nombres viejos: hace falta `docker compose down -v` para verlos.
L7: Página de producto en la ruta `#producto/ID` (vuelve con el botón atrás y se mantiene al recargar), con imagen, descripción, stock y compra. El catálogo muestra miniaturas y enlaza cada nombre a su página. Campo nuevo `image_url` (V4), opcional; el catálogo demo usa ilustraciones SVG en `frontend/public/img/products/` (no son fotos; se reemplazan cambiando la URL). `GET /api/products/{id}` pasa a usarse desde el frontend.
L8: Revisión de endpoints sin uso en el frontend.
- Pasan al frontend: login y registro (diálogo "Cuenta de prueba", que aclara que no hace falta registrarse y que la cuenta se borra en el reinicio de 6 horas), `GET /api/users/me` (valida la sesión guardada y muestra el usuario), `GET /api/orders/{id}` (página `#pedido/ID`; la vuelta de Mercado Pago usa `external_reference` para abrirla), `DELETE /api/carts/{id}` (vaciar carrito) y, en el panel admin, editar nombre y precio, reponer stock, borrar y restaurar productos.
- Quedan solo en Scalar y Postman: CRUD de categorías, `GET /api/categories/{id}`, `GET /api/orders/user/{userId}`, `PATCH /api/carts/{id}/recover` y `/api/users`.
- Se elimina `PATCH /api/orders/{id}/pay` y `PAYMENTS_MANUAL`: marcaba pedidos como pagados sin cobrar y duplicaba el flujo de Mercado Pago. Los tests llevan el pedido a PAID con el webhook y el gateway simulado.
- Una sesión con cuenta propia ya no se renueva en silencio con la cuenta demo cuando vence el token: se cierra y se pide volver a entrar.
L9: Revisión de responsive. Las filas del catálogo se adaptan al ancho de la lista (container queries) y no al de la ventana, porque junto a la barra lateral y el carrito la lista puede ser angosta incluso en pantallas grandes. En anchos medios el buscador pasa a su propia fila; los botones, enlaces y pestañas no se parten en varias líneas; la tabla del pedido oculta la columna de precio unitario en pantallas muy chicas. Verificado a 15 anchos (280 a 1920 px) en las 6 vistas: sin desborde horizontal ni elementos que se pisen.
L10: Correcciones graves de la demo pública.
- El frontend ya no ofrece registro ni login con email: solo Cliente y Admin. Al entrar se abre como Cliente y en modo claro; los dos se pueden cambiar. Cada rol guarda su sesión, así que volver de Admin a Cliente retoma el mismo carrito y pedidos. Registro y login siguen en la API (Scalar y Postman).
- `demo-login` como cliente crea un visitante propio con su carrito (antes todos compartían `customer@demo.com`). El reset borra a todos los usuarios salvo el admin demo.
- Catálogo con clave fija (`demo_key`, V5). El reset busca productos y categorías por clave, borra lo creado por visitantes y restaura nombre, precio, stock, categoría e imagen. Antes, borrar un producto y crear otro con el mismo nombre hacía fallar el reset para siempre.
- El admin demo ya no puede leer `/api/users` (salvo `/me`): exponía los emails de otros visitantes.
L11: Correcciones medias de pagos y datos.
- Motivo de cancelación (`cancel_reason`, V6): CUSTOMER, EXPIRED o PAYMENT_FAILED. Un pago aprobado sobre un pedido que canceló el cliente se reembolsa; si venció la reserva o se rechazó un intento anterior, se vuelve a reservar como antes.
- Estado `REFUNDED`: un reembolso o contracargo del pago de un pedido pagado lo marca así. Si no se despachó, las unidades vuelven a disponibles; si ya salió, quedan vendidas.
- Mercado Pago: timeouts (5 s conexión, 15 s lectura); errores de red devuelven 502. La consulta del pago y la creación del checkout se hacen fuera de la transacción, así el lock del pedido no espera al proveedor. Los reembolsos siguen dentro: si fallan, se revierte todo y el webhook se reintenta (la clave de idempotencia evita reembolsar dos veces). De paso, la cancelación por reserva vencida al iniciar el pago ya no se revierte.
- Las fechas de los pedidos se publican en UTC (`Instant`), y el navegador las muestra en hora local.
- Tope de 1.000.000 de unidades por producto: el restock ya no puede desbordar.
L12: Correcciones menores y página de perfil.
- Un token inválido o vencido ya no bloquea endpoints públicos: la petición sigue como anónima y los protegidos responden 401 con el motivo.
- `FORWARD_HEADERS_STRATEGY` (por defecto `none`): solo detrás de un proxy se confía en `X-Forwarded-For`; así nadie falsea su IP para esquivar el rate limit.
- `hibernate.default_batch_fetch_size=50`: los listados cargan ítems, productos, categorías y usuarios en lotes en vez de una consulta por fila.
- Un carrito abandonado se reactiva solo al usarlo (antes quedaba bloqueado hasta llamar a `recover`).
- El frontend traduce los errores de la API al español; la API sigue respondiendo en inglés.
- Limpieza: sin nombres de clase completos dentro del código.
- Página "Mi perfil" (`#perfil`) con `GET /api/users/me`: muestra solo la cuenta del token, para cliente y admin. Decisión: nadie ve perfiles ajenos desde el frontend, tampoco el admin demo, para no exponer datos de visitantes.

L13: Pagos con Digital Money House en lugar de Mercado Pago.
- La tienda es un comercio en la billetera propia (repo `digital-money-house`): se autentica con client credentials de Keycloak (`DMH_CLIENT_ID`/`DMH_CLIENT_SECRET`), crea un cobro por pedido y manda al comprador a confirmarlo en la billetera. `DmhGateway` reemplaza a `MercadoPagoGateway`; las reglas de stock, vencimiento y reembolso no cambian.
- El webhook de la billetera usa el mismo esquema de firma que ya validábamos (`x-signature`, HMAC-SHA256 de id, request-id y ts), ahora con `DMH_WEBHOOK_SECRET`.
- Nuevo: el admin puede reembolsar un pedido pagado (`POST /api/admin/orders/{id}/refund`) y ve el saldo y las ventas de la cuenta de la tienda (`GET /api/admin/wallet/sales`).
- El checkout ya no ofrece tarjeta o transferencia: se paga con la billetera y la reserva dura 15 minutos. `paymentMethod` sigue en la API.
L14: Envío y devoluciones.
- La dirección la da el cliente al crear el pedido (cuerpo `{shippingAddress}`); al despachar, la tienda genera el seguimiento (`MOS-…`). `PATCH /ship` ya no lleva cuerpo y devuelve el pedido.
- La dirección vive en el perfil (`GET`/`PUT /api/users/me/address`, V8). Los visitantes de la demo ya traen una inventada, el checkout la propone y lo que se escribe ahí queda como la nueva por defecto. El admin despacha con un solo botón: usa la dirección del pedido o, en pedidos viejos sin una, la del perfil del cliente.
- Línea de tiempo del pedido (creado, pagado, despachado, entregado y los pasos de la devolución) para cliente y admin, con las fechas de cada paso (`paidAt` nuevo en el pedido).
- La Tienda y la billetera se enlazan: "Mi billetera" (`DMH_WALLET_URL`, expuesta en `GET /api/config`) y "Ir a la Tienda" (`MOSTRADOR_URL` en la billetera), los dos en pestaña nueva.
- Devoluciones: el cliente las pide una vez, hasta 30 días después de la entrega, con motivo. El admin aprueba (código `DEV-…`) o rechaza con motivo. Al recibir el paquete se reembolsa todo a la billetera y las unidades vuelven a disponibles, en una transacción. Estados nuevos RETURN_REQUESTED, RETURN_APPROVED y RETURNED (V7). Los ingresos cuentan los pedidos con devolución pendiente, no los devueltos.
L15: Barra de stock y nombre.
- La barra muestra solo lo que hay hoy: disponibles (verde) y reservadas (amarillo). Las vendidas quedan en el texto: son un acumulado, y en la barra hacían que un producto repuesto pareciera incompleto.
- La tienda pasa a llamarse "Tienda" en todo lo visible (antes "Mostrador"). Los identificadores técnicos (cliente `mostrador` de Keycloak, `DMH_CLIENT_ID`, claves de localStorage) no cambian, para no romper configuraciones existentes.
