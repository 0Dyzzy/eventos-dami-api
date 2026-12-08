# API de Eventos y Compras

API REST en Spring Boot (Java 21) para publicar eventos y vender entradas. El
resumen de cada compra se publica en RabbitMQ y un consumidor lo guarda en S3 y
en la base de datos.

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

| Método | Ruta | Descripción |
| --- | --- | --- |
| `GET` | `/api/eventos` | Lista los eventos disponibles (nombre, fecha, precio y stock). |
| `POST` | `/api/eventos` | Crea un evento y lo persiste en la base de datos. |
| `GET` | `/api/eventos/{id}` | Obtiene un evento por id. |
| `POST` | `/api/compras` | Compra entradas de un evento y devuelve el resumen. |
| `GET` | `/api/compras/{id}` | Recupera una compra almacenada. |
| `GET` | `/api/compras/{id}/resumen` | Genera el PDF del resumen y lo descarga. |
| `POST` | `/api/compras/{id}/resumen` | Publica el resumen en RabbitMQ (`202 Accepted`). |
| `GET` | `/api/compras/{id}/resumen/guardado` | Resumen ya guardado por el consumidor (`404` mientras no exista). |
| `GET` | `/api/compras/{id}/resumen/s3` | Descarga el PDF desde S3. |
| `GET` | `/api/compras/{id}/resumen/info` | Metadatos del PDF guardado en S3. |
| `PUT` | `/api/compras/{id}/resumen` | Reemplaza el PDF en S3. |
| `DELETE` | `/api/compras/{id}/resumen` | Elimina el PDF de S3. |
| `GET` | `/health` | Health check para probes. |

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

El panel de RabbitMQ queda en <http://localhost:15672> (`guest` / `guest`). La
guía paso a paso para probar la cola está en
[`docs/manual-rabbitmq.md`](docs/manual-rabbitmq.md).

Las variables `SPRING_RABBITMQ_*` (host, puerto, usuario, clave y virtual host)
se documentan en `.env.example`. En los tests no se usa un broker real: el
listener no arranca y el publicador se sustituye por un doble en memoria.
