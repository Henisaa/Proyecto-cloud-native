# ms-rutaexpress-report

Microservicio de reportería, proyecciones analíticas y KPIs operativos de RutaExpress.

## Cómo funciona

- Consume eventos de envíos desde Apache Kafka (`shipments.events`) bajo el grupo `ms-rutaexpress-report-group` y mantiene una proyección por `shipmentId` en Oracle Database (o H2 en perfil `local`) gestionada con migraciones Flyway.
- Garantiza **idempotencia temporal** mediante `last_event_id` y timestamp, evitando que eventos desordenados o repetidos retrocedan el estado de un envío.
- Calcula indicadores operativos (total de envíos, envíos por hora, tiempo promedio de entrega / *lead time*, distribución por estado y servicios más demandados) acelerando lecturas con caché **Caffeine**, invalidada automáticamente al actualizar cada snapshot.
- Deserializa con `ErrorHandlingDeserializer`, valida payloads con Spring Validation y propaga `X-Correlation-Id` / `X-Trace-Id` en SLF4J MDC mediante `RecordInterceptor`.
- Gestiona fallos transitorios con `DefaultErrorHandler` y `ExponentialBackOff`, y publica fallos no recuperables o agotados en `shipments.events.report.DLT` mediante `DeadLetterPublishingRecoverer`.

## Endpoints principales

- `GET /api/report/kpis?range=last24h`: KPIs operativos por rango (`last1h`, `last24h`, `last7d`, `last30d`).
- `GET /api/report/top-services?range=last7d`: ranking de servicios más demandados.
- `GET /actuator/health`, `GET /actuator/prometheus`, `/swagger-ui/index.html`.

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring Data JPA y Hibernate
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
docker build -t ms-rutaexpress-report:local ms-rutaexpress-report
```

### Con Gradle Wrapper (requiere JDK)

**Linux / macOS:**
```sh
cd ms-rutaexpress-report
./gradlew test bootJar
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
export KAFKA_LISTENERS_ENABLED=false   # opcional si no hay Kafka levantado
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-report
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8084`.

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- Base de datos (perfil `prod`): `SPRING_PROFILES_ACTIVE=prod`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`.
- Kafka: `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_LISTENERS_ENABLED`.
- Servidor: `PORT`.
