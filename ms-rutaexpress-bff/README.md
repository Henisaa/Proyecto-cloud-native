# ms-rutaexpress-bff

Backend for Frontend (BFF) y gateway interno autenticado de RutaExpress.

## Cómo funciona

- Actúa como único punto de entrada de negocio detrás de Nginx (`frontend-v2`) sin base de datos propia.
- Valida tokens JWT emitidos por Microsoft Entra ID (firma, *issuer*, *audience* y vigencia), aplica autorización granular por roles (`ADMIN`, `DESPACHADOR`, `CLIENTE`, `AUDITOR`) y reenvía el token `Bearer` hacia los microservicios internos.
- Agrega bloques independientes para el dashboard, envíos, catálogo, auditoría, reportes y estado de salud de servicios (`/api/bff/status`).
- Reenvía las operaciones administrativas de RabbitMQ (`/api/admin/mq/*`) y Apache Kafka (`/api/admin/kafka/*`), incluyendo administración de tópicos, consumer groups, Kafka Streams, pruebas de carga (con timeout ampliado dedicado para ráfagas masivas) y manejo/reprocesamiento DLT.
- Usa caché en memoria con Caffeine para consultas frecuentes y timeouts configurables en los clientes HTTP internos.

## Endpoints principales

- `/api/bff/auth/me`: perfil y roles del usuario autenticado.
- `/api/bff/dashboard`, `/api/bff/status`: resumen operativo y salud de microservicios.
- `/api/bff/shipments/**`: creación, listado, detalle, cambio de estado, reintento de cupo y auditoría de envíos.
- `/api/bff/catalog/**`: consulta y administración de servicios, tarifas y capacidades.
- `/api/bff/audit/**` y `/api/bff/report/**`: auditoría y KPIs.
- `/api/admin/mq/**` y `/api/admin/kafka/**` (alias `/api/bff/admin/**`): administración de RabbitMQ, Kafka, Kafka Streams, pruebas de carga y DLT (solo `ADMIN`).

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring Web (RestClient)
- Spring Cache y Caffeine
- Jackson
- SpringDoc OpenAPI / Swagger UI
- Spring Boot Actuator, Micrometer y Prometheus
- Gradle Wrapper, JUnit y Mockito
- Docker

## Cómo compilar y ejecutar localmente

### Con Docker (desde la raíz del repositorio)

```sh
# Levantar todo el stack
docker compose up --build

# O construir solo este microservicio (ejecuta tests dentro del build)
docker build -t ms-rutaexpress-bff:local ms-rutaexpress-bff
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-bff
./gradlew test bootJar
export SECURITY_ENABLED=false
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-bff
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8080`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Servicios internos: `CATALOG_SERVICE_URL`, `SHIPMENTS_SERVICE_URL`, `NOTIFY_SERVICE_URL`, `AUDIT_SERVICE_URL`, `REPORT_SERVICE_URL`, `MQ_ADMIN_SERVICE_URL`, `KAFKA_ADMIN_SERVICE_URL`.
- Timeouts HTTP: `rutaexpress.http.connect-timeout-ms`, `rutaexpress.http.read-timeout-ms`.
- Servidor: `PORT`.
