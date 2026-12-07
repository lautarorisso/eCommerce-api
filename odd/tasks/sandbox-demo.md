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
S5 — Pagos sandbox Mercado Pago: crear preferencia/checkout de prueba por orden; webhook que valida y actualiza el estado de la orden y descuenta/confirma stock; idempotente.
S6 — Documentación de pagos: tarjetas de prueba en el README para simular pago aprobado y pago rechazado, y cómo observar el webhook actualizando orden y stock.
S7 — Admin: con el token demo de admin se puede crear un producto, cambiar estado de envío y ver métricas básicas de venta (endpoint de métricas: ventas totales, cantidad de órdenes por estado, productos más vendidos).
S8 — Scalar con ejemplos de request y response cargados en cada endpoint (anotaciones OpenAPI).
S9 — Reset cada 6 horas (tarea programada): borra órdenes y carritos de prueba, restaura el stock inicial y el catálogo/usuarios demo.
S10 — Rate limiting (ya existe, revisar que cubra demo-login y checkout), manejo global de errores con respuestas RFC 7807 (`application/problem+json`) estandarizadas, y `/health` activo (Actuator) público.
S11 — Frontend ultra minimalista (Astro): login demo, catálogo con búsqueda/filtros/paginación, carrito, checkout.
S12 — Colección Postman pública y automática: generada desde el OpenAPI (en CI) y publicada como artefacto/archivo versionado, con variable de token demo.

### Tasks

T1 — S10 — RFC 7807 global, /health — TODO
T2 — S1, S2 — demo-login + usuarios demo — TODO
T3 — S3 — catálogo de ~30 productos con variantes — TODO
T4 — S4 — reserva de stock — TODO
T5 — S5, S6 — Mercado Pago sandbox + webhook + docs de tarjetas — TODO
T6 — S7 — endpoints/métricas de admin — TODO
T7 — S8 — ejemplos OpenAPI/Scalar — TODO
T8 — S9 — reset cada 6 horas — TODO
T9 — S11 — frontend Astro — TODO
T10 — S12 — colección Postman automática — TODO

### Log

L1: Usuario cambia de idea: producción pasa a ser un sandbox público con acceso instantáneo. Se registra la spec completa. El PR #7 (secretos obligatorios) se mergea solo con lo alineado a esta dirección.
