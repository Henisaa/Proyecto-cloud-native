# ms-rutaexpress-catalog

Microservicio de catálogo de servicios, tarifas y gestión de capacidad operativa por zona y vehículo.

## Cómo funciona

- Persiste servicios de envío, tarifas y capacidades disponibles en Oracle Database (o H2 en perfil `local`) mediante migraciones Flyway, con caché en memoria Caffeine invalidada tras commit.
- Consume comandos asíncronos desde RabbitMQ (`q.rutaexpress.command` enlazada a `ex.rutaexpress.cmd`): `capacity.reserve` y `capacity.release`.
- Aplica control de concurrencia optimista (`@Version`) y bloqueos ordenados para evitar sobreasignación de cupos, garantizando idempotencia por `commandId` y unicidad por `shipmentId`.
- Publica resultados (`catalog.capacity.reserved`, `catalog.capacity.rejected`, `catalog.capacity.released`) en `ex.rutaexpress.events` (RabbitMQ) con confirmación manual (ACK), reintentos acotados y envío a DLQ (`q.rutaexpress.command.dlq`) ante fallos definitivos.
- Publica eventos de cambios del catálogo en Apache Kafka (`catalog.events`) tras confirmar la transacción, usando productor configurado con compresión Snappy, batching e idempotencia.

## Endpoints principales

- `GET /api/catalog/services`: consulta de servicios disponibles.
- `GET /api/catalog/capacities` y rutas administrativas de creación/edición de servicios, tarifas y capacidades (controladas por roles `ADMIN`, `DESPACHADOR` y `CLIENTE`).
- `GET /actuator/health`, `GET /actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring Data JPA y Hibernate
- Spring AMQP (RabbitMQ)
- Spring for Apache Kafka
- Spring Cache y Caffeine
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
docker build -t ms-rutaexpress-catalog:local ms-rutaexpress-catalog
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-catalog
./gradlew test bootJar
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-catalog
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8081`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Base de datos: `SPRING_PROFILES_ACTIVE`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.
- RabbitMQ: `RABBITMQ_ADDRESSES`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBIT_PREFETCH`, `RABBIT_RETRY_MAX_ATTEMPTS`, `RABBIT_RETRY_INITIAL_MS`, `RABBIT_DLQ_CONSUMER_ENABLED`.
- Kafka: `KAFKA_ENABLED`, `KAFKA_BOOTSTRAP_SERVERS`.
- Servidor: `PORT`.
