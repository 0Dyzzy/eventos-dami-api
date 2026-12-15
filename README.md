# API de Eventos y Compras

API REST en Spring Boot (Java 21) para publicar eventos y vender entradas. 

## Modelo de datos  

| Tabla | Campos |
| --- | --- |
| `eventos` | `id`, `nombre`, `fecha`, `precio`, `entradas_disponibles` |
| `compras` | `id`, `evento_id`, `cantidad`, `precio_unitario`, `precio_total`, `fecha_compra` |

`compras` guarda el precio unitario y total al momento de la compra, para que un
cambio posterior en el evento no altere los comprobantes ya emitidos. 

## Endpoints

| Método | Ruta | Descripción |
| --- | --- | --- |
| `GET` | `/api/eventos` | Lista los eventos disponibles (nombre, fecha, precio y stock). |
| `POST` | `/api/eventos` | Crea un evento y lo persiste en la base de datos. |
| `GET` | `/api/eventos/{id}` | Obtiene un evento por id. |
| `POST` | `/api/compras` | Compra entradas de un evento y devuelve el resumen. |
| `GET` | `/api/compras/{id}` | Recupera una compra almacenada. |
| `GET` | `/health` | Health check para probes. **No** exige token. |

## Seguridad

Todos los endpoints salvo `/health` exigen un JWT válido emitido por Azure AD B2C
(`SecurityConfig` + `spring-boot-starter-oauth2-resource-server`). La aplicación es
un *resource server*: no maneja usuarios ni contraseñas, solo valida el encabezado
`Authorization: Bearer <token>` (firma, `exp` y audiencia).

Configurar solo el issuer en el `.env` (ver `.env.example`):

```
AZURE_B2C_ISSUER=https://<tenant>.b2clogin.com/<tenant>.onmicrosoft.com/v2.0/?p=<politica>
```

Spring Boot descubre `jwk-set-uri` y el resto de la metadata OIDC a partir del
issuer. Sin `AZURE_B2C_ISSUER` la aplicación **no arranca**.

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
