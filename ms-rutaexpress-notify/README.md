# ms-rutaexpress-notify

Microservicio de notificaciones por correo electrónico, generación de documentos PDF en memoria y notificaciones push opcionales.

## Cómo funciona

- Sin base de datos relacional ni API pública de negocio: opera de forma puramente dirigida por eventos desde RabbitMQ.
- Consume `q.rutaexpress.notification` (enlazada al exchange `ex.rutaexpress.events` con `notification.#`) procesando `notification.email.send`, `notification.warehouse.ticket` y `notification.label.generate`.
- Garantiza **idempotencia** en **Redis** reclamando cada `eventId` antes de ejecutar la acción, liberándolo ante fallo recuperable y conservando los eventos completados con expiración automática.
- Genera etiquetas y tickets en memoria con **OpenPDF** y los adjunta a correos enviados vía SMTP (**Mailpit** en local). Soporta notificaciones push opcionales con **Firebase**.
- Usa confirmación manual (ACK) tras completar el envío, reintentos acotados con backoff exponencial para fallos recuperables y NACK sin requeue hacia `q.rutaexpress.notification.dlq` para errores definitivos, con registro en logs y métricas (`rutaexpress.notify.dlq.messages`).

## Endpoints principales

- `GET /actuator/health`: estado de salud y readiness.
- `GET /actuator/prometheus`: métricas Prometheus (protegido con rol `ADMIN` en modo seguro).

## Tecnologías utilizadas

- Java
- Spring Boot
- Spring Security (OAuth / JWT Resource Server)
- Spring AMQP (RabbitMQ)
- Spring Data Redis
- Spring Mail (SMTP)
- OpenPDF
- Firebase Admin SDK (opcional)
- Jackson
- Spring Boot Actuator, Micrometer y Prometheus
- Mailpit (entorno local)
- Gradle Wrapper, JUnit, Mockito y Testcontainers
- Docker

## Cómo compilar y ejecutar localmente

### Con Docker (desde la raíz del repositorio)

```sh
# Levantar todo el stack
docker compose up --build

# O construir solo este microservicio (ejecuta tests dentro del build)
docker build -t ms-rutaexpress-notify:local ms-rutaexpress-notify
```

### Con Gradle Wrapper (requiere JDK)

Requiere RabbitMQ, Redis y un servidor SMTP (por ejemplo Mailpit) disponibles.

**Linux / macOS:**
```sh
cd ms-rutaexpress-notify
./gradlew test bootJar
export SECURITY_ENABLED=false
export RABBITMQ_USERNAME=ruta_local
export RABBITMQ_PASSWORD=RutaLocalRabbit2026
./gradlew bootRun
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-notify
.\gradlew.bat test bootJar
$env:SECURITY_ENABLED="false"
$env:RABBITMQ_USERNAME="ruta_local"
$env:RABBITMQ_PASSWORD="RutaLocalRabbit2026"
.\gradlew.bat bootRun
```

Escucha en `http://localhost:8082`. Los correos enviados en local pueden revisarse en Mailpit (`http://localhost:8025`).

## Variables de entorno relevantes

- Seguridad: `SECURITY_ENABLED`, `AZURE_AD_ISSUER_URI`, `AZURE_AD_AUDIENCE`, `AZURE_AD_CLIENT_ID`.
- RabbitMQ: `RABBITMQ_ADDRESSES`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBIT_PREFETCH`, `RABBIT_RETRY_MAX_ATTEMPTS`, `RABBIT_RETRY_INITIAL_MS`, `RABBIT_DLQ_CONSUMER_ENABLED`.
- Redis y correo: `REDIS_HOST`, `MAIL_HOST`, `MAIL_PORT`, `NOTIFY_FROM`, `FIREBASE_CREDENTIALS_PATH`.
- Servidor: `PORT`.
