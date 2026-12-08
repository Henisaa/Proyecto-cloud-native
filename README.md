# RutaExpress

Plataforma Cloud-Native de gestión de envíos de última milla. Integra **orquestación asíncrona con RabbitMQ** (reservas de capacidad, compensaciones, notificaciones por correo/PDF y colas de errores DLQ) con **event streaming y analítica en tiempo real sobre Apache Kafka** (eventos de dominio, auditoría histórica, métricas/KPIs, Kafka Streams y administración de clúster), bajo seguridad **OAuth / JWT con Microsoft Entra ID** y la consola operativa **frontend-v2**.

---

## Cómo funciona cada componente

1. **Consola operativa y seguridad (`frontend-v2` + Microsoft Entra ID + BFF)**:
   - El usuario inicia sesión en `frontend-v2` (`http://localhost:4200`) mediante **Microsoft Entra ID (MSAL)**, obteniendo un token JWT con sus roles (`ADMIN`, `DESPACHADOR`, `CLIENTE`, `AUDITOR`).
   - **Nginx** sirve los activos estáticos de `frontend-v2` y actúa como proxy inverso de `/api/` hacia **ms-rutaexpress-bff**.
   - **ms-rutaexpress-bff** y los microservicios internos validan firma, *issuer*, *audience* y vigencia del JWT, aplicando autorización por rol (`CLIENTE` solo accede a sus propios envíos por `oid`; `DESPACHADOR` opera envíos y capacidad; `AUDITOR` consulta trazabilidad; `ADMIN` administra catálogo, reportes, RabbitMQ y Kafka).

2. **Ciclo de vida de envíos y mensajería asíncrona (RabbitMQ)**:
   - Al crear o aceptar un envío, **ms-rutaexpress-shipments** persiste el registro en **Oracle Database** y publica el comando `capacity.reserve` en el exchange *direct* `ex.rutaexpress.cmd`.
   - **ms-rutaexpress-catalog** consume `q.rutaexpress.command`, valida y reserva cupo por zona/vehículo de forma idempotente (`commandId` y clave única por `shipmentId`), y responde con eventos `catalog.capacity.reserved`, `rejected` o `released` en `ex.rutaexpress.events`.
   - **ms-rutaexpress-notify** consume `q.rutaexpress.notification`, deduplica en **Redis** y genera correos y documentos PDF en memoria (**OpenPDF**) enviados por SMTP (**Mailpit** en entorno local).
   - **ms-rutaexpress-rabbit-admin** administra la topología, colas, exchanges, bindings, políticas de retención, alertas y DLQ del clúster RabbitMQ.
   - Todos los consumidores AMQP utilizan **ACK manual**, reintentos acotados con backoff exponencial y **NACK sin reencolar** hacia colas **DLQ** (`q.rutaexpress.*.dlq`).

3. **Event streaming, analítica y operación de Kafka**:
   - Tras confirmar la transacción en Oracle (`afterCommit`), **ms-rutaexpress-shipments** y **ms-rutaexpress-catalog** publican eventos de dominio con compresión Snappy, batching, idempotencia y cabeceras de trazabilidad (`X-Correlation-Id`, `X-Trace-Id`, `X-Event-Id`) en **`shipments.events`**, **`audit.timeline`** y **`catalog.events`**.
   - **ms-rutaexpress-audit** (`ms-rutaexpress-audit-group`) consume los tópicos de dominio y guarda una traza inmutable en Oracle, usando la tabla `PROCESSED_MESSAGES` para garantizar idempotencia.
   - **ms-rutaexpress-report** (`ms-rutaexpress-report-group`) consume `shipments.events`, mantiene proyecciones analíticas en Oracle, invalida su caché **Caffeine** y expone KPIs y servicios más demandados.
   - **ms-rutaexpress-kafka-admin** gestiona brokers, tópicos, particiones, configuraciones y consumer groups; ejecuta la topología **Kafka Streams** (`rutaexpress-streams-processor`) sobre `shipments.events` (*map, filter, branch, count, reduce* y ventanas Tumbling/Hopping consultables por Interactive Queries); incluye el productor/consumidor de particiones (`tutorial-particiones`), pruebas de carga (`sensor-topic` / `analytics-group`) y simulación/reprocesamiento DLT (`ordenes-creadas` / `.DLT`).

```mermaid
flowchart LR
  Frontend["frontend-v2 + MSAL"] -->|JWT| Nginx["Nginx Proxy (/api)"]
  Nginx --> BFF["ms-rutaexpress-bff"]
  BFF --> Shipments["ms-rutaexpress-shipments"]
  BFF --> Catalog["ms-rutaexpress-catalog"]
  BFF --> RabbitAdmin["ms-rutaexpress-rabbit-admin"]
  BFF --> KafkaAdmin["ms-rutaexpress-kafka-admin"]
  BFF --> Audit["ms-rutaexpress-audit"]
  BFF --> Report["ms-rutaexpress-report"]

  Shipments -->|"Comandos / Eventos / DLQ"| RabbitMQ["Clúster RabbitMQ"]
  RabbitMQ --> Catalog
  RabbitMQ --> Notify["ms-rutaexpress-notify"]
  RabbitMQ --> Shipments

  Shipments -.->|"afterCommit: shipments.events / audit.timeline"| Kafka["Clúster Apache Kafka + ZooKeeper"]
  Catalog -.->|"afterCommit: catalog.events"| Kafka
  Kafka -->|"ms-rutaexpress-audit-group"| Audit
  Kafka -->|"ms-rutaexpress-report-group"| Report
  Kafka <-->|"AdminClient + Streams + DLT"| KafkaAdmin

  Shipments --> Oracle["Oracle Database"]
  Catalog --> Oracle
  Audit --> Oracle
  Report --> Oracle
  Notify --> Redis["Redis"]
  Notify --> Mailpit["Mailpit SMTP"]
```

---

## Microservicios y módulos

| Carpeta | Responsabilidad | Puerto interno |
|---|---|---|
| `frontend-v2` | Consola operativa web con MSAL y proxy Nginx hacia el BFF | `8080` (`4200` en host) |
| `frontend` | Aplicación web alternativa en Angular | `8080` |
| `ms-rutaexpress-bff` | Gateway interno / BFF: validación JWT, roles, agregación y proxy autenticado | `8080` |
| `ms-rutaexpress-catalog` | Servicios, tarifas, capacidad por zona/vehículo, consumidor AMQP y productor Kafka | `8081` |
| `ms-rutaexpress-notify` | Notificaciones email/PDF desde RabbitMQ con idempotencia en Redis | `8082` |
| `ms-rutaexpress-audit` | Consumidor Kafka y API de auditoría / timeline inmutable | `8083` |
| `ms-rutaexpress-report` | Consumidor Kafka, proyecciones KPI en Oracle, caché Caffeine y DLT | `8084` |
| `ms-rutaexpress-shipments` | Gestión de envíos, reconciliación AMQP y productor post-commit Kafka | `8085` |
| `ms-rutaexpress-rabbit-admin` | Administración REST del clúster RabbitMQ y políticas de retención/DLQ | `8086` |
| `ms-rutaexpress-kafka-admin` | Administración Kafka, Kafka Streams, Load Tester y reprocesamiento DLT | `8087` |
| `infra` | Infraestructura modular por capas y scripts de operación | — |

---

## Tecnologías utilizadas

| Capa | Tecnologías |
|---|---|
| **Backend** | Java, Spring Boot, Spring Security (OAuth / JWT Resource Server), Spring Data JPA, Hibernate, Spring Validation, Spring AMQP, Spring for Apache Kafka, Kafka Streams, Jackson, Caffeine Cache, SpringDoc OpenAPI / Swagger UI, Spring Boot Actuator, Micrometer, Prometheus, OpenPDF, Gradle Wrapper |
| **Frontend** | HTML, CSS, JavaScript, Tailwind CSS, Tabler Icons, Microsoft Authentication Library (MSAL), Nginx, Node.js (pruebas unitarias), Angular (frontend alternativo) |
| **Mensajería y Streaming** | RabbitMQ, Apache Kafka, Apache ZooKeeper, Kafka UI |
| **Bases de datos y Caché** | Oracle Database, Flyway, H2 (perfil local y pruebas), Redis |
| **Correos y Contenedores** | Mailpit (SMTP y bandeja web), Docker, Docker Compose, Caddy |
| **Pruebas y CI/CD** | JUnit, Mockito, Testcontainers, JaCoCo, Playwright, Python, GitHub Actions |

---

## Cómo compilar y ejecutar localmente

### Opción 1 (Recomendada): Stack completo con Docker Compose

No requiere instalar JDK, Gradle, Node ni Oracle en tu equipo. Desde la raíz del repositorio con Docker en ejecución:

```sh
docker compose up --build
```

O en segundo plano esperando a que los contenedores pasen sus healthchecks:

```sh
docker compose up -d --build --wait
```

> [!NOTE]
> El archivo `compose.yaml` de la raíz incluye valores predeterminados de desarrollo (no es obligatorio crear `.env`). Si deseas personalizar puertos o credenciales antes de inicializar volúmenes, copia `.env.example` a `.env`.

#### Accesos locales

| Servicio | URL | Notas |
|---|---|---|
| **Consola operativa (`frontend-v2`)** | `http://localhost:4200` | Punto de entrada principal; Nginx proxea `/api/` al BFF |
| **Kafka UI** | `http://localhost:8090` | Inspección de brokers, tópicos, mensajes y consumer groups |
| **RabbitMQ Management** | `http://localhost:15672` / `http://localhost:15673` | Usuario: `ruta_local` · Contraseña: `RutaLocalRabbit2026` |
| **Mailpit** | `http://localhost:8025` | Bandeja de correos y PDFs generados por `notify` |
| **Kafka Admin directo** | `http://127.0.0.1:8087` (y `8888`) | Protegido por JWT (`ROLE_ADMIN`) |

#### Comandos útiles de Docker Compose

```sh
# Ver estado de contenedores y logs en tiempo real
docker compose ps
docker compose logs -f

# Reconstruir y reiniciar un servicio específico
docker compose up -d --build --no-deps bff frontend

# Detener conservando volúmenes
docker compose down

# Detener eliminando volúmenes para reiniciar desde cero
docker compose down -v
```

### Opción 2: Compilar y probar un microservicio individualmente con Gradle

Requiere tener **JDK** instalado (`JAVA_HOME` configurado). Cada microservicio incluye su propio Gradle Wrapper:

**Linux / macOS:**
```sh
cd ms-rutaexpress-shipments   # o cualquier ms-rutaexpress-*
./gradlew test bootJar
```

**Windows (PowerShell):**
```powershell
cd ms-rutaexpress-shipments
.\gradlew.bat test bootJar
```

Para ejecutarlo en modo local (con base de datos H2 en memoria cuando aplique):

```sh
export SECURITY_ENABLED=false
export SPRING_PROFILES_ACTIVE=local
./gradlew bootRun
```

Consulta el `README.md` dentro de cada carpeta `ms-rutaexpress-*` para ver los endpoints, variables de entorno y pasos específicos de cada microservicio.

---

## Autores

Equipo RutaExpress ([Henisaa/Proyecto-cloud-native](https://github.com/Henisaa/Proyecto-cloud-native)).
