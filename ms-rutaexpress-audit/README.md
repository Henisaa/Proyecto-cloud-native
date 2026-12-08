# ms-rutaexpress-audit

Microservicio de auditoría y timeline inmutable de eventos de RutaExpress.

## Cómo funciona

- Consume eventos de dominio desde Apache Kafka (`shipments.events`, `audit.timeline` y `catalog.events`) bajo el grupo de consumidores `ms-rutaexpress-audit-group`.
- Persiste una traza inmutable en Oracle Database (o H2 en perfil `local`) conservando `eventId`, actor, entidad, tipo de evento, origen, payload y timestamp.
- Garantiza **idempotencia** con restricción única por `eventId` y la tabla de control `PROCESSED_MESSAGES` bajo el patrón *Check-then-Act*.
- Deserializa con `ErrorHandlingDeserializer`, valida payloads con Spring Validation y propaga `X-Correlation-Id` / `X-Trace-Id` a SLF4J MDC mediante `RecordInterceptor`.
- Gestiona fallos transitorios con `DefaultErrorHandler` y `ExponentialBackOff`, y envía fallos no recuperables o agotados a `<topic>.audit.DLT` mediante `DeadLetterPublishingRecoverer`.
- Expone consultas REST protegidas por JWT para los roles `ADMIN` y `AUDITOR`.

## Endpoints principales

- `GET /api/audit`: lista paginada de eventos de auditoría.
- `GET /api/audit/entidad/{idEntidad}`: timeline por identificador de entidad.
- `GET /api/audit/tipo/{tipoEntidad}`: eventos filtrados por tipo de entidad.
- `GET /actuator/health`, `GET /actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring Data JPA y Hibernate
- Spring for Apache Kafka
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
docker build -t ms-rutaexpress-audit:local ms-rutaexpress-audit
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-audit
./gradlew test bootJar
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
export KAFKA_LISTENERS_ENABLED=false   # opcional si no hay Kafka levantado
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-audit
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8083`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Base de datos (perfil `prod`): `SPRING_PROFILES_ACTIVE=prod`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.
- Kafka: `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_LISTENERS_ENABLED`.
- Servidor: `PORT`.
