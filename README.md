# Servicio de Validación ACH Karpay

Servicio backend que valida cuentas bancarias enviadas por fintechs a través de la red ACH, construido para
el ejercicio "Prueba Técnica Backend Senior — Validación de Cuentas Bancarias ACH".

## Stack

Java 17, Spring Boot 3.3.5, Maven, PostgreSQL, Flyway, Redis, Kafka, Resilience4j, Spring Security
(JWT), springdoc-openapi (Swagger), Testcontainers, Docker.

## Arquitectura

```
Fintech ── JWT ──> [ValidationController] ──> ValidationService ──> ValidationPersistenceService (JPA/Postgres)
                                               │                        │
                                               │                        └─ publica evento de dominio (después del commit)
                                               ▼
                                          AchClient (WebClient + Resilience4j Retry/CircuitBreaker/Timeout)
                                               │
                                               ▼
                                     [AchSimulatorController] "/ach/validate"  (sustituto de la red ACH real)
                                               │  (async, retraso de 2-5s)
                                               ▼
                                     [AchWebhookController] "/api/v1/webhooks/ach"  (callback firmado con HMAC)
                                               │
                                               ▼
                                          WebhookService ──> actualiza el estado de Validation, idempotente vía webhook_events

ValidationDomainEvent ──(AFTER_COMMIT)──> KafkaEventPublisher ──> topic "ach.validation-events" ──> ValidationEventConsumer (demo)

IdempotencyService: caché Redis (ruta rápida) + restricción única validations.idempotency_key (respaldo durable)
AuditService: cada transición de estado se escribe en audit_logs
```

Estructura de paquetes: `config`, `security`, `domain` (+`enums`), `repository`, `dto` (`request`/`response`),
`service`, `events`, `controller`, `exception` — todos bajo `com.karpay.ach`.

## Cómo ejecutarlo

```bash
docker-compose up --build
```

Esto inicia Postgres, Redis, Kafka (KRaft, sin Zookeeper) y la aplicación en `http://localhost:8080`.
Flyway ejecuta las migraciones (esquema + usuarios de demo) automáticamente al arrancar.

Swagger UI: `http://localhost:8080/swagger-ui.html`
Health check: `http://localhost:8080/actuator/health`

Para ejecutarlo localmente sin Docker para la propia aplicación: inicia solo la infraestructura
(`docker-compose up postgres redis kafka`) y ejecuta `mvn spring-boot:run`. En ese modo la app usa
el listener de Kafka publicado en `localhost:9094` (perfil por defecto), distinto del `kafka:9092`
que solo resuelve dentro de la red de docker-compose (perfil `docker`, usado cuando la app misma
corre como contenedor) - por eso Kafka expone dos listeners en `docker-compose.yml`.

### Puertos publicados al host

| Servicio  | Puerto host | Notas |
|-----------|-------------|-------|
| App       | `8080`      | REST API + Swagger UI + actuator |
| Postgres  | `5433`      | **No es 5432** - se corrió ese puerto a propósito para no chocar con un Postgres nativo de Windows que suele ocupar el 5432 por defecto en setups con Docker Desktop + WSL2. El contenedor sigue hablando internamente en 5432; solo cambia el mapeo hacia el host. |
| Redis     | `6379`      | Estándar |
| Kafka     | `9094`      | Listener para clientes que corren en el host (`mvn spring-boot:run`, un cliente Kafka de escritorio, etc). El listener interno `kafka:9092` solo resuelve dentro de la red de docker-compose - no lo publiques ni intentes usarlo desde el host. |

### Conectarse a Postgres desde DBeaver / un cliente SQL

- Host: `localhost`
- Port: `5433`
- Database: `karpay_ach`
- Username: `karpay`
- Password: `karpay`

Si el login falla con "password authentication failed" a pesar de usar estas credenciales, casi
siempre es porque **otro Postgres** (nativo de Windows, otro proyecto, etc.) está escuchando en el
mismo puerto del lado del host - revisa con `netstat -ano | findstr :5433` (PowerShell) o
`docker ps` (¿el contenedor `karpaypruebatecnica-postgres-1` está corriendo y `healthy`?) antes de
sospechar de las credenciales.

### Usuarios de demo (sembrados por `V2__seed_users.sql`)

| usuario   | contraseña     | rol      |
|-----------|----------------|----------|
| admin     | `Admin#2026`    | ADMIN    |
| fintech1  | `Fintech#2026`  | FINTECH  |
| auditor1  | `Auditor#2026`  | AUDITOR  |

## Probando la API de extremo a extremo

```bash
# 1. Iniciar sesión
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"fintech1","password":"Fintech#2026"}' | jq -r .accessToken)

# 2. Crear una validación (Idempotency-Key protege contra envíos duplicados accidentales)
curl -s -X POST localhost:8080/api/v1/validations \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-key-1' \
  -d '{"customerDocument":"12345678","bankCode":"007","accountType":"SAVINGS","accountNumber":"1234567890"}'
# -> 201 { "validationId": "...", "status": "PROCESSING", "achReference": "ACH...", ... }

# 3. Repetir exactamente la misma llamada -> 200 con el MISMO validationId, sin crear una nueva fila
curl -s -X POST localhost:8080/api/v1/validations \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-key-1' \
  -d '{"customerDocument":"12345678","bankCode":"007","accountType":"SAVINGS","accountNumber":"1234567890"}'

# 4. Consultar el estado - el simulador ACH incorporado llama automáticamente después de 2-5s
curl -s localhost:8080/api/v1/validations/<validationId> -H "Authorization: Bearer $TOKEN"
# -> el estado pasa a APPROVED o DECLINED una vez que llega el callback simulado de ACH
```

No necesitas llamar al webhook manualmente - `POST /ach/validate` se simula en el propio proceso y
automáticamente dispara el callback firmado hacia `POST /api/v1/webhooks/ach`. Para llamar al webhook
a mano (por ejemplo, para probar un estado específico), firma el cuerpo crudo con `app.ach.webhook-hmac-secret`:

```bash
BODY='{"reference":"ACH123456","status":"APPROVED"}'
SECRET='change-this-ach-webhook-shared-secret'
SIG=$(printf '%s' "$BODY" | openssl dgst -sha256 -hmac "$SECRET" | sed 's/^.* //')
curl -s -X POST localhost:8080/api/v1/webhooks/ach \
  -H 'Content-Type: application/json' -H "X-ACH-Signature: $SIG" -d "$BODY"
# -> 200 { "processed": true, "reference": "ACH123456", "status": "APPROVED", "message": "Validation status updated" }
# (si ya se había procesado antes ese mismo reference+status, "processed" viene en false: reentrega idempotente, no-op)
```

## Colección Bruno (`docs/bruno/`)

Hay una colección de [Bruno](https://www.usebruno.com/) lista para probar todo el flujo sin usar
`curl` a mano: `bruno/api/{auth,validations,webhooks}/`.

1. Abre la carpeta `bruno/` como colección en Bruno.
2. **Selecciona el entorno `karpay-ach-local`** en el dropdown de arriba a la derecha (dice "No
   Environment" por defecto). **Este paso es obligatorio** - sin un entorno seleccionado, todas las
   variables `{{...}}` se envían literalmente sin resolver y vas a ver 403/404/401 confusos sin
   ninguna razón aparente.
3. Corre en orden: `auth/01-login-fintech` → `validations/01-create-validation` → el resto. Cada
   request documenta en su bloque `docs` qué otras requests necesita haber corrido antes.
4. Las peticiones "negativas" (`validations/05-create-validation-forbidden-for-auditor`,
   `validations/04-get-validation-not-found`, `webhooks/03-webhook-invalid-signature`) están
   *diseñadas* para fallar con 403/404/401 - revisa la pestaña **Tests** de cada una, no solo el
   código de estado, para confirmar que el resultado es el esperado.

Si algo no cuadra, los scripts de login y de creación de validación imprimen un `console.error` en
la consola de Bruno cuando detectan que una variable esperada (token, `achReference`, etc.) no se
guardó - normalmente por no haber seleccionado el entorno.

## Decisiones de diseño

**Idempotencia (Parte 3).** `IdempotencyService` resuelve una clave a partir del header
`Idempotency-Key`, o la deriva de forma determinista a partir de
`customerDocument+bankCode+accountNumber+accountType` cuando el header no está presente. Esa clave
se cachea en Redis (`idem:<key>` → `validationId`, TTL configurable vía `app.idempotency.ttl-hours`)
como ruta rápida; `validations.idempotency_key` lleva una restricción única como respaldo durable
para la condición de carrera en la que dos solicitudes fallan la caché de forma concurrente
(`ValidationService` captura la `DataIntegrityViolationException` resultante y devuelve la fila que
ganó). Una validación genuinamente nueva devuelve `201`; una repetición devuelve `200` con el
resultado original.

**Integración ACH y resiliencia (Parte 4).** `AchClient` envuelve una llamada `WebClient` con un
`.timeout(...)` reactivo más `@Retry`/`@CircuitBreaker` de Resilience4j (configuración en
`application.yml`). Una vez agotados los reintentos o con el breaker abierto, el fallback lanza
`AchServiceException`, que `ValidationService` convierte en una validación `FAILED` en lugar de un
5xx al llamador — la solicitud en sí tuvo éxito (queda registrada y trazable), solo falló el envío a
ACH.

**Webhook asíncrono (Parte 5).** `POST /ach/validate` se simula en el propio proceso
(`AchSimulatorController`) ya que no hay un sandbox ACH real para este ejercicio; responde
`PROCESSING` de inmediato y, vía `@Async`, llama de vuelta a nuestro propio
`POST /api/v1/webhooks/ach` 2-5s después con `APPROVED`/`DECLINED`, imitando el comportamiento
asíncrono real. El webhook es idempotente mediante una tabla `webhook_events` con una restricción
única `(reference, status)` - un evento reentregado es un no-op seguro.

**Seguridad (Parte 6).** JWT (HS256, `jjwt`) emitido por `/api/v1/auth/login` contra la tabla
`app_users` (BCrypt), validado por un `JwtAuthenticationFilter` personalizado. Los roles
`ADMIN`/`FINTECH`/`AUDITOR` se aplican tanto a nivel de URL (`SecurityConfig`) como por método
(`@PreAuthorize`) - solo FINTECH/ADMIN pueden crear validaciones, los tres roles pueden leer. El
webhook de ACH **no** está protegido por JWT (un proveedor ACH real no tendría uno de nuestros
tokens); en su lugar se autentica con una firma HMAC-SHA256 sobre el cuerpo crudo
(`X-ACH-Signature`), razón por la cual el controlador lee el cuerpo de la solicitud como un string
crudo antes de cualquier binding JSON.

**Arquitectura orientada a eventos.** Los cambios de estado se publican como `ApplicationEvent`s de
Spring dentro de la misma transacción que los persiste, y se retransmiten a Kafka
(`ach.validation-events`) solo `AFTER_COMMIT` (`ValidationEventListener`) - de modo que nunca se
publica nada para un cambio que se revirtió. `ValidationEventConsumer` es un consumidor downstream
de demostración (por ejemplo, un servicio de notificaciones).

**Trazabilidad.** Cada transición de estado (`CREATED`, `ACH_PROCESSING`/`ACH_FAILED`,
`WEBHOOK_APPROVED`/`WEBHOOK_DECLINED`) se escribe en `audit_logs` con su actor y payload.

**Manejo de errores.** Todo pasa por `GlobalExceptionHandler` (`@RestControllerAdvice`) con un
`ErrorResponse` uniforme (`timestamp`, `status`, `error`, `message`, `path`, `fieldErrors`).
Importante: los rechazos de **Spring Security** (401/403) no llegan a un `@RestControllerAdvice` por
defecto - `ExceptionTranslationFilter` los intercepta antes y devuelve una respuesta genérica de
Spring, no nuestro JSON. `SecurityConfig` configura explícitamente un `AccessDeniedHandler` y un
`AuthenticationEntryPoint` que delegan al `HandlerExceptionResolver` de Spring MVC para que 401/403
también salgan con el mismo formato (y quedan registrados en el log con el principal/authorities
presentes en ese momento, útil para depurar problemas de rol/token). También se maneja
`MethodArgumentTypeMismatchException` (p. ej. un UUID mal formado en la URL) como `400` en vez de
dejar que se filtre como `500` con stack trace.

## Supuestos más allá de la especificación mínima

El PDF enumera "tablas mínimas" - fueron necesarias algunas adiciones para construir un servicio
real y seguro:

- **`app_users`** tabla + BCrypt + JWT: la especificación requiere roles/JWT reales pero no define
  un almacén de usuarios.
- **`validations.fintech_id`** (nullable) y **`validations.idempotency_key`** (único): trazabilidad
  multi-tenant y el requisito anti-duplicados de la Parte 3.
- **`webhook_events`** tabla (única `reference+status`): detecta callbacks ACH reentregados.
- **`audit_logs`** tabla: requisito transversal de trazabilidad.
- La solicitud de creación de validación no tiene `name`/`email`/`documentType` del cliente; un
  `Customer` se hace upsert por `document_number` con esos campos nullable/`"UNKNOWN"` en el primer
  registro.
- Los IDs son UUIDs en lugar del formato secuencial `"123"` del ejemplo ilustrativo del PDF.

## Pruebas

```bash
mvn test                              # solo pruebas unitarias (no requiere Docker)
mvn test -Dtest=AchValidationFlowIT    # prueba de integración con Testcontainers (requiere Docker)
```

- `JwtServiceTest`, `HmacSignatureServiceTest` - pruebas unitarias, no requieren servicios externos.
- `AchClientTest` - MockWebServer como sustituto de ACH, cubre el camino exitoso y el timeout de
  respuesta. Verificado como exitoso en este entorno.
- `AchValidationFlowIT` - contexto completo de Spring + **Testcontainers** (contenedores reales de
  Postgres y Redis) con la red ACH simulada vía `MockWebServer`. Cubre creación → 201, repetición
  idempotente → 200 sin fila duplicada, 404, control de acceso basado en roles, y el webhook
  incluyendo su propia idempotencia y verificación de firma. Nombrada con sufijo `IT` a propósito:
  los patrones de archivo por defecto de Maven Surefire no la detectan, así que un `mvn test` simple
  nunca requiere Docker.

`AchValidationFlowIT` requiere un daemon de Docker en ejecución (Testcontainers) - ver
"Testcontainers no encuentra un entorno Docker válido" en Troubleshooting si falla con
`IllegalStateException: Could not find a valid Docker environment` aunque `docker ps` funcione bien.
El resto de la suite (`mvn compile`, `mvn package`, los tests unitarios de arriba) no depende de esto.

## Troubleshooting

### Kafka: `UnknownHostException: kafka` al correr `mvn spring-boot:run`

Significa que la app está usando el listener interno de Kafka (`kafka:9092`, solo resuelve dentro de
la red de docker-compose) en vez del listener de host (`localhost:9094`). El perfil por defecto
(`application.yml`) ya apunta a `localhost:9094`, y el perfil `docker` (usado cuando la app misma
corre como contenedor) apunta a `kafka:9092` - si ves este error, confirma con qué perfil está
corriendo la app (`SPRING_PROFILES_ACTIVE`) y que coincide con dónde se está ejecutando (host vs.
dentro del compose).

### Bruno: 403/404/401 en todas las peticiones protegidas, o un `{{variable}}` literal en el body/log del servidor

El entorno **`karpay-ach-local`** no está seleccionado en el dropdown de arriba a la derecha de
Bruno. Sin entorno activo, ninguna variable se resuelve (queda como texto literal `{{fintechToken}}`,
`{{achReference}}`, etc.), lo que rompe el header `Authorization` y el body del webhook. Selecciona
el entorno y vuelve a correr desde "Login as Fintech". Los logs del servidor
(`JwtAuthenticationFilter`, `WebhookService`) muestran justamente esto si pasa:
`"Authorization header: present but not Bearer"` o `"No validation found with achReference=undefined"`.

### Bruno: 403 solo en las peticiones con `auth: bearer` en el bloque de método (aunque el token esté bien)

Si declaras `auth: bearer` en el bloque de método (`post { ... auth: bearer }`) sin un bloque
`auth { bearer { token: ... } }` explícito, Bruno puede gestionar el header `Authorization` por su
cuenta (vacío) y pisar el header manual `Authorization: Bearer {{token}}` que hayas puesto a mano.
Todas las peticiones de la colección (`bruno/api/validations/*.bru`) ya usan `auth: none` y gestionan
el header manualmente por esta razón - si agregas una petición nueva que necesite JWT, sigue el
mismo patrón (no uses `auth: bearer` a menos que también configures el token en el bloque `auth {}`).

### Testcontainers no encuentra un entorno Docker válido (`IllegalStateException: Could not find a valid Docker environment`)

Puede pasar aunque `docker ps` y `docker-compose up` funcionen perfectamente: algunas builds de
Docker Desktop (sobre todo en WSL2) exponen `/var/run/docker.sock` a través de un proxy que no sirve
correctamente versiones antiguas de la API Docker que el probe de arranque de Testcontainers usa
para validar que hay un Docker disponible, devolviendo una respuesta vacía en vez de la info real
del daemon. Es una incompatibilidad de tooling entre Testcontainers y esa build de Docker Desktop,
no un problema del código del proyecto - no depende de la versión de Testcontainers usada. Si te
pasa, prueba en un entorno de CI o una máquina con Docker Engine nativo de Linux; el resto de la
suite (`mvn compile`, `mvn package`, los tests unitarios de `mvn test`) no depende de esto en
absoluto.