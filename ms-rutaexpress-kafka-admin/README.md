# ms-rutaexpress-kafka-admin

Microservicio de administración de Apache Kafka, procesamiento en tiempo real con Kafka Streams, pruebas de carga y manejo de errores con DLT.

## Cómo funciona

- **Administración de clúster (`AdminClient`)**: consulta brokers, crea/inspecciona/elimina tópicos (protegiendo tópicos núcleo salvo `force=true`), ajusta configuraciones (`retention.ms`, `retention.bytes`, `cleanup.policy`, `min.insync.replicas`, `compression.type`), amplía particiones e inspecciona consumer groups y su lag.
- **Reconciliación de topología**: `POST /api/kafka-admin/topology` crea los tópicos base (`tutorial-particiones`, `shipments.events`, `catalog.events`, `audit.timeline` y sus DLT) y `POST /api/kafka/tuning/init` crea `sensor-topic`, `ordenes-creadas` y `ordenes-creadas.DLT`.
- **Particiones y offsets (`/api/kafka/send`)**: garantiza la existencia de `tutorial-particiones` antes de producir, demostrando *Round Robin* sin clave y *Sticky Partitioning* con clave mediante `TutorialPartitioner`, consumido por `KafkaTutorialConsumer` (`mi-grupo-educativo`).
- **Kafka Streams (`rutaexpress-streams-processor`)**: procesa en tiempo real `shipments.events` con operaciones *stateless* (`map`, `filter`, `branch`), agregaciones *stateful* (`count`, `reduce` sobre State Stores locales) y ventanas temporales (*Tumbling* y *Hopping*), consultables vía Interactive Queries (`/api/kafka/streams/state`) y ejercitables mediante `/api/kafka/streams/simulate`.
- **Tuning y pruebas de carga (`/api/test/*`)**: productor configurado con batching, `linger.ms`, compresión Snappy, búfer ampliado e idempotencia; incluye ráfagas paralelas (`/api/test/start`), carga sostenida (`/api/test/sustained`) y `SlowConsumer` (`analytics-group`) para observar Consumer Lag.
- **Manejo de errores y DLT (`/api/kafka/errors/*`, `/api/kafka/dlt`)**: `ErrorHandlingDeserializer`, validación de payloads, reintentos con `ExponentialBackOff`, envío de *poison pills* a `.DLT` con `DeadLetterPublishingRecoverer`, idempotencia *Check-then-Act*, trazabilidad por `X-Correlation-Id` en MDC y reprocesamiento desde DLT.

## Endpoints principales

- Administración: `/api/kafka-admin/cluster`, `/api/kafka-admin/topics/**`, `/api/kafka-admin/topology`, `/api/kafka-admin/groups/**`.
- Particiones y mensajes: `GET|POST /api/kafka/send`, `GET /api/kafka/messages`.
- Kafka Streams: `GET /api/kafka/streams/state`, `GET|POST /api/kafka/streams/simulate`.
- Pruebas de carga y tuning: `POST /api/kafka/tuning/init`, `GET|POST /api/test/start`, `GET|POST /api/test/sustained`, `GET /api/test/status`.
- Manejo de errores y DLT: `GET /api/kafka/errors/state`, `POST /api/kafka/errors/simulate`, `GET /api/kafka/dlt`, `POST /api/kafka/dlt/reprocess`.
- Salud y observabilidad: `/actuator/health`, `/actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring for Apache Kafka
- Apache Kafka Clients (AdminClient, Producer, Consumer)
- Apache Kafka Streams
- Spring Validation
- Jackson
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
docker build -t ms-rutaexpress-kafka-admin:local ms-rutaexpress-kafka-admin
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-kafka-admin
./gradlew test bootJar
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-kafka-admin
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8087`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Kafka: `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_REPLICATION_FACTOR`, `KAFKA_ADMIN_TIMEOUT_SECONDS`.
- Servidor: `PORT`.
