# ms-rutaexpress-shipments

Microservicio principal de gestión del ciclo de vida de envíos de RutaExpress.

## Cómo funciona

- Persiste envíos y su auditoría operativa en Oracle Database (o H2 en perfil `local`) mediante migraciones Flyway, con control de concurrencia optimista (`@Version`) y propiedad por identificador estable de usuario (`oid`).
- Orquesta el ciclo de vida de cada envío (`CREADO`, `ACEPTADO`, `EN_BODEGA`, `EN_RUTA`, `ENTREGADO`, `CANCELADO`) validando transiciones y exigiendo capacidad confirmada (`RESERVADA` o `NO_APLICA`) antes de pasar a bodega.
- Publica comandos asíncronos de reserva y liberación de cupo (`capacity.reserve`, `capacity.release`) en el exchange `ex.rutaexpress.cmd` de RabbitMQ, y eventos de estado y notificación (`shipment.status.*`, `notification.*`) en `ex.rutaexpress.events`.
- Consume `q.rutaexpress.audit` (`shipment.#` y `catalog.#`) con ACK manual, reintentos acotados y envío a DLQ (`q.rutaexpress.audit.dlq`), deduplicando resultados por `eventId` y reconciliando periódicamente reservas sin respuesta o liberaciones pendientes.
- Tras confirmar cada transacción en base de datos (`afterCommit`), publica eventos de dominio en Apache Kafka (`shipments.events` y `audit.timeline`) con compresión Snappy, batching, idempotencia y cabeceras `X-Correlation-Id`, `X-Trace-Id` y `X-Event-Id`.

## Endpoints principales

- `GET /api/shipments` y `GET /api/shipments/{id}`: listado paginado con filtros y detalle (los usuarios `CLIENTE` solo ven sus propios envíos).
- `POST /api/shipments`: creación de envío (`ADMIN`, `DESPACHADOR`, `CLIENTE`).
- `PUT /api/shipments/{id}/status` y `POST /api/shipments/{id}/capacity/retry`: transición de estado y reintento de reserva de cupo (`ADMIN`, `DESPACHADOR`).
- `GET /api/shipments/summary`: resumen de envíos por estado.
- `GET /api/shipments/{id}/audit`: historial de auditoría del envío (`ADMIN`, `DESPACHADOR`, `AUDITOR`).
- `GET /actuator/health`, `GET /actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring Data JPA y Hibernate
- Spring AMQP (RabbitMQ)
- Spring for Apache Kafka
- Spring Web (RestClient)
- Spring Validation
- Jackson
- Flyway
- Oracle Database y H2
- SpringDoc OpenAPI / Swagger UI
- Spring Boot Actuator, Micrometer y Prometheus
- Gradle Wrapper, JUnit, Mockito y Testcontainers
- Docker

## Cómo compilar y ejecutar localmente

### Con Docker (desde la raíz del repositorio)

```sh
# Levantar todo el stack
docker compose up --build

# O construir solo este microservicio (ejecuta tests dentro del build)
docker build -t ms-rutaexpress-shipments:local ms-rutaexpress-shipments
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-shipments
./gradlew test bootJar
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-shipments
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8085`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Base de datos: `SPRING_PROFILES_ACTIVE`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.
- Integraciones: `CATALOGO_ENABLED`, `CATALOG_SERVICE_URL`, `NOTIFY_WAREHOUSE_EMAIL`.
- RabbitMQ: `RABBITMQ_ADDRESSES`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBIT_PREFETCH`, `RABBIT_RETRY_MAX_ATTEMPTS`, `RABBIT_RETRY_INITIAL_MS`, `RABBIT_DLQ_CONSUMER_ENABLED`.
- Kafka: `KAFKA_ENABLED`, `KAFKA_BOOTSTRAP_SERVERS`.
- Servidor: `PORT`.
