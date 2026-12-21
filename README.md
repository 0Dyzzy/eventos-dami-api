# API de Eventos y Compras

API REST en Spring Boot (Java 21) para publicar eventos y vender entradas. El
resumen de cada compra se publica en RabbitMQ y un consumidor lo guarda en S3 y
en la base de datos. Todos los endpoints (salvo `/health`) exigen un JWT de
Azure AD B2C. 

## Modelo de datos  

| Tabla | Campos |
| --- | --- |
| `eventos` | `id`, `nombre`, `fecha`, `precio`, `entradas_disponibles` |
| `compras` | `id`, `evento_id`, `cantidad`, `precio_unitario`, `precio_total`, `fecha_compra` |
| `resumenes_compra` | `id`, `compra_id`, datos del comprobante, `bucket`, `clave`, `mensaje_id`, `fecha_creacion` |

`compras` guarda el precio unitario y total al momento de la compra, para que un
cambio posterior en el evento no altere los comprobantes ya emitidos.
`resumenes_compra` guarda ese mismo snapshot junto a la referencia del PDF en S3
(el binario no se duplica en la base de datos) y tiene un índice único por
`compra_id`.

## Endpoints 

| Método | Ruta | Descripción | Rol |
| --- | --- | --- | --- |
| `GET` | `/api/eventos` | Lista los eventos disponibles (nombre, fecha, precio y stock). | ADMIN / CLIENTE |
| `POST` | `/api/eventos` | Crea un evento y lo persiste en la base de datos. | ADMIN |
| `GET` | `/api/eventos/{id}` | Obtiene un evento por id. | ADMIN / CLIENTE |
| `POST` | `/api/compras` | Compra entradas de un evento y devuelve el resumen. | ADMIN / CLIENTE |
| `GET` | `/api/compras/{id}` | Recupera una compra almacenada. | ADMIN |
| `GET` | `/api/compras/{id}/resumen` | Genera el PDF del resumen y lo descarga. | ADMIN / CLIENTE |
| `POST` | `/api/compras/{id}/resumen` | Publica el resumen en RabbitMQ (`202 Accepted`). | ADMIN / CLIENTE |
| `GET` | `/api/compras/{id}/resumen/guardado` | Resumen ya guardado por el consumidor (`404` mientras no exista). | ADMIN / CLIENTE |
| `GET` | `/api/compras/{id}/resumen/s3` | Descarga el PDF desde S3. | ADMIN / CLIENTE |
| `GET` | `/api/compras/{id}/resumen/info` | Metadatos del PDF guardado en S3. | ADMIN |
| `PUT` | `/api/compras/{id}/resumen` | Reemplaza el PDF en S3. | ADMIN |
| `DELETE` | `/api/compras/{id}/resumen` | Elimina el PDF de S3. | ADMIN |
| `GET` | `/health` | Health check para probes. **No** exige token. | público |

## Seguridad

Todos los endpoints salvo `/health` exigen un JWT válido emitido por Azure AD B2C
(`SecurityConfig` + `spring-boot-starter-oauth2-resource-server`). La aplicación es
un *resource server*: no maneja usuarios ni contraseñas, solo valida el encabezado
`Authorization: Bearer <token>` (firma, `exp` y audiencia).

Los roles salen del claim `extension_Role` (`ADMIN` / `CLIENTE`): un cliente puede
ver la cartelera (`GET /api/eventos` y `/api/eventos/{id}`), comprar entradas
(`POST /api/compras`) y generar, publicar, descargar y consultar el resumen de una
compra (`/api/compras/{id}/resumen`, `/resumen/s3` y `/resumen/guardado`). La
administración de eventos, la consulta de compras y el reemplazo/borrado de
resúmenes es exclusiva del administrador.

Configurar solo el issuer en el `.env` (ver `.env.example`):

```
AZURE_B2C_ISSUER=https://<tenant>.b2clogin.com/<tenant>.onmicrosoft.com/v2.0/?p=<politica>
```

Spring Boot descubre `jwk-set-uri` y el resto de la metadata OIDC a partir del
issuer. Sin `AZURE_B2C_ISSUER` la aplicación **no arranca**. Si el tenant no
publica la metadata esperada se puede fijar `AZURE_B2C_JWKS_URI`.

### Probar con curl

```bash
export TOKEN=<jwt del B2C>
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/eventos
```

En Postman: *Authorization → Type: OAuth 2.0*, token obtenido con el *client
credentials grant* del tenant; o pegar el JWT directo como *Bearer Token*.

### Verificación sin Azure (prueba local de la cadena)

Se puede firmar un JWT propio con RSA y validar que la API lo acepta y rechaza los
malos, sin tocar el tenant:

```bash
openssl genrsa -out priv.pem 2048 && openssl rsa -in priv.pem -pubout -out pub.pem
docker run -p 8080:8080 -v "$PWD:/keys:ro" eventos-api:local \
  --spring.security.oauth2.resourceserver.jwt.public-key-location=file:/keys/pub.pem \
  --spring.security.oauth2.resourceserver.jwt.audiences=eventosdami-api
```

Ojo con el nombre: en Spring Boot 4 la propiedad es **`public-key-location`** (en
Boot 3 era `public-key`).

Los tests no dependen de la red: usan el post-procesador `jwt()` de
`spring-security-test` (`SeguridadApiIntegrationTest` fija el contrato: sin token 401,
`/health` 200, con token 200/201).

## Flujo del resumen de compra

```
POST /api/compras/{id}/resumen        202 Accepted + Location
        │
        ▼
ResumenCompraService ──► exchange resumenes.exchange (direct)
                         routing key: resumen.guardar
        │
        ▼
cola resumenes.compra.guardar ──(3 intentos fallidos)──► resumenes.compra.guardar.dlq
        │
        ▼
ResumenCompraListener ──► ResumenCompraPersistenciaService
                            ├─ sube el PDF a S3
                            └─ inserta la fila en resumenes_compra (idempotente)
        │
        ▼
GET /api/compras/{id}/resumen/guardado
```

- El mensaje lleva el PDF en Base64 y el snapshot de la compra, por lo que el
  consumidor no vuelve a consultar la base de datos.
- `POST` responde `202` con `Location: /api/compras/{id}/resumen/guardado`; ese
  `GET` responde `404` hasta que el consumidor procesa el mensaje.
- Un mensaje inválido (sin compra, Base64 corrupto, PDF inválido) se rechaza sin
  reencolar y termina en la DLQ. Un error recuperable se reintenta 3 veces con
  espera creciente y luego pasa a la DLQ.
- La topología usa un solo exchange (`resumenes.exchange`, direct) con dos
  bindings: `resumen.guardar` → cola de trabajo y `resumen.guardar.dlq` → DLQ.
- Si RabbitMQ no está disponible, el `POST` responde `503` con `ProblemDetail`.

## Levantar el entorno local

```bash
docker compose up -d                       # RabbitMQ (5672) + panel (15672)
./mvnw spring-boot:run                     # API en http://localhost:8080
```

El panel de RabbitMQ queda en <http://localhost:15672> (`eventos` /
`eventos-dami-pass`, o los valores de `RABBITMQ_DEFAULT_USER` /
`RABBITMQ_DEFAULT_PASS` si se sobreescriben en el `.env`).

Las variables `SPRING_RABBITMQ_*` (host, puerto, usuario, clave y virtual host)
se documentan en `.env.example`. En los tests no se usa un broker real: el
listener no arranca y el publicador se sustituye por un doble en memoria.

## Despliegue en EC2 (GitHub Actions)

El workflow `.github/workflows/main.yml` (push a `main`) construye la imagen de la
API, la publica en Docker Hub y por SSH levanta en la misma instancia EC2 dos
contenedores sobre una red Docker compartida (`eventos-net`):

```
EC2
├── red docker: eventos-net
│   ├── rabbitmq  (rabbitmq:3.13-management, volumen rabbitmq-data,
│   │              hostname fijo rabbitmq, --restart unless-stopped)
│   └── my-app    (API, SPRING_RABBITMQ_HOST=rabbitmq, puerto 8080 publicado)
└── panel de RabbitMQ: 127.0.0.1:15672 (solo loopback; ver por túnel SSH)
```

- **Red**: `my-app` resuelve el broker por el nombre de contenedor `rabbitmq`;
  AMQP (5672) no se publica al host y no hace falta abrir ese puerto en el
  Security Group.
- **Credenciales**: se usan un usuario propio y una clave propia (no `guest`,
  que RabbitMQ rechaza si la conexión no viene de loopback). En GitHub hay que
  configurar la variable `RABBITMQ_USER` y el secreto `RABBITMQ_PASSWORD`; el
  workflow falla temprano si faltan.
- **Persistencia**: el volumen `rabbitmq-data` conserva colas, exchanges y
  definiciones entre reinicios y redeploys. El contenedor se recrea en cada
  deploy con `--hostname rabbitmq` para que el nodo (`rabbit@rabbitmq`) siga
  apuntando al mismo directorio del volumen. `RABBITMQ_DEFAULT_USER/PASS` solo
  se aplican al inicializar un volumen vacío; para cambiar la clave de un
  volumen existente hay que hacerlo con `rabbitmqctl change_password`.
- **Orden de arranque**: el pipeline espera a que RabbitMQ esté `healthy`
  (`rabbitmq-diagnostics -q ping`) antes de arrancar `my-app`.
- **Panel**: `docker run` publica 15672 solo en `127.0.0.1`; para abrirlo desde
  tu equipo:

  ```bash
  ssh -L 15672:localhost:15672 <usuario>@<EC2_HOST>
  # luego abrir http://localhost:15672
  ```

Si RabbitMQ no está disponible, la API responde `503` en `POST /api/compras/{id}/resumen`
(gracias a `spring.rabbitmq.connection-timeout=3s`).
