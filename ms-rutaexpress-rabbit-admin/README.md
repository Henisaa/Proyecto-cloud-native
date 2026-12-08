# ms-rutaexpress-rabbit-admin

Microservicio de administración, reconciliación de topología y monitoreo del clúster RabbitMQ.

## Cómo funciona

- No utiliza base de datos propia; encapsula la operación de RabbitMQ en `RabbitAdminService` y consulta métricas del clúster a través de la **RabbitMQ Management API**.
- Al arrancar reconcilia automáticamente la topología base (exchanges, colas de trabajo y colas DLQ) y aplica políticas de retención, longitud máxima y comportamiento de desborde (*reject-publish* en colas de trabajo y *drop-head* en DLQ).
- Permite consultar nodos del clúster, colas, alertas de profundidad DLQ, métricas, exchanges, bindings y políticas; crear o eliminar recursos (protegiendo los recursos núcleo salvo `force=true`); actualizar políticas de retención; y publicar mensajes de prueba usando *publisher confirms* y *mandatory routing*.
- Todas sus rutas internas (`/api/mq-admin/**`) están protegidas exclusivamente para el rol `ADMIN` y son expuestas a través del BFF bajo `/api/admin/mq/**`.

## Endpoints principales

- `GET /api/mq-admin/cluster`, `/queues`, `/alerts`, `/metrics`, `/exchanges`, `/bindings`, `/policies`.
- `POST /api/mq-admin/queues`, `/exchanges`, `/bindings`, `/topology`, `/exchanges/{name}/messages`.
- `PUT /api/mq-admin/retention`.
- `DELETE /api/mq-admin/queues/{name}`, `/exchanges/{name}`, `/bindings`.
- `GET /actuator/health`, `GET /actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring AMQP (RabbitMQ)
- Spring Web (RestClient hacia RabbitMQ Management API)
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
docker build -t ms-rutaexpress-rabbit-admin:local ms-rutaexpress-rabbit-admin
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-rabbit-admin
./gradlew test bootJar
export SECURITY_ENABLED=false
export RABBITMQ_USERNAME=ruta_local
export RABBITMQ_PASSWORD=RutaLocalRabbit2026
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-rabbit-admin
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:RABBITMQ_USERNAME="ruta_local"
$env:RABBITMQ_PASSWORD="RutaLocalRabbit2026"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8086`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- RabbitMQ: `RABBITMQ_ADDRESSES`, `RABBITMQ_MANAGEMENT_URLS`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST`.
- Políticas y monitoreo: `MQ_COMMAND_TTL_MS`, `MQ_DLQ_TTL_MS`, `MQ_MAX_LENGTH`, `MQ_POLL_INTERVAL_MS`, `MQ_ALERT_THRESHOLD`.
- Servidor: `PORT`.
