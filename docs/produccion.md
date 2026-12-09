# Producción

La Tienda se despliega junto a Digital Money House, en el mismo servidor gratuito de Oracle Cloud, publicada con un Cloudflare Tunnel. La guía completa, paso a paso, para los dos proyectos está en el repo de la billetera: [digital-money-house/deploy/README.md](https://github.com/lautarorisso/digital-money-house/blob/main/deploy/README.md).

Lo propio de este repo:

- `docker-compose.prod.yml` saca los puertos publicados, suma el contenedor `cloudflared` y conecta la app a la red `apps-shared`, donde la billetera la encuentra como `tienda-app`. También activa `FORWARD_HEADERS_STRATEGY=native`, para que los límites por IP vean al visitante y no al túnel.
- `.env.production.example` trae las variables de producción: la billetera se alcanza por la red interna (`http://api-gateway:8080/...` y `http://keycloak:8081/...`) y las direcciones públicas van en `APP_BASE_URL` y `DMH_WALLET_URL`.
- En Cloudflare, el *public hostname* de la Tienda apunta a `HTTP` → `app:8080`.

Levantarla, después de la billetera:

```bash
docker network create apps-shared   # una vez por servidor; si ya existe, no pasa nada
cp .env.production.example .env.production   # y completalo
docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.production up -d --build
```
