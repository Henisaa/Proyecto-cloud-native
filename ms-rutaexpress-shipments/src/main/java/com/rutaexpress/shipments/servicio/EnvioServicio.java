package com.rutaexpress.shipments.servicio;

import com.rutaexpress.shipments.cliente.CapacidadNoDisponibleException;
import com.rutaexpress.shipments.cliente.CatalogoCliente;
import com.rutaexpress.shipments.cliente.ResultadoCapacidad;
import com.rutaexpress.shipments.configuracion.Actor;
import com.rutaexpress.shipments.dominio.CrearEnvioRequest;
import com.rutaexpress.shipments.dominio.Envio;
import com.rutaexpress.shipments.dominio.EnvioFiltros;
import com.rutaexpress.shipments.dominio.EnvioRepositorio;
import com.rutaexpress.shipments.dominio.EnvioResponse;
import com.rutaexpress.shipments.dominio.EstadoCapacidad;
import com.rutaexpress.shipments.dominio.EstadoEnvio;
import com.rutaexpress.shipments.dominio.PaginaResponse;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaRepositorio;
import com.rutaexpress.shipments.dominio.RegistroAuditoriaResponse;
import com.rutaexpress.shipments.dominio.ResumenEnviosResponse;
import com.rutaexpress.shipments.eventos.EnvioEventPublisher;
import com.rutaexpress.shipments.mensajeria.IdsComando;
import com.rutaexpress.shipments.mensajeria.MensajeriaPublicador;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Reglas de envíos. Cada operación persiste el cambio y publica sus mensajes dentro de la misma transacción:
 * el envío solo queda cambiado si el broker confirmó los comandos, eventos y solicitudes de notificación.
 * La reserva de capacidad es asíncrona: al aceptar se envía el comando capacity.reserve y catalog responde
 * con su resultado; la respuesta HTTP no espera ese procesamiento.
 *
 * Reglas de consistencia:
 *  - Un envío solo sale a bodega con la capacidad RESERVADA (P1-01).
 *  - Los comandos de capacidad van al final de la operación y con identificadores controlados (P1-04).
 *  - Un cliente solo ve sus propios envíos (P1-08).
 */
@Service
public class EnvioServicio {

    public static final int MAX_TAMANO_PAGINA = 100;

    private static final Logger logger = LoggerFactory.getLogger(EnvioServicio.class);
    private static final String ALFABETO_TRACKING = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final EnvioRepositorio repositorio;
    private final RegistroAuditoriaRepositorio registros;
    private final CatalogoCliente catalogoCliente;
    private final EnvioEventPublisher eventPublisher;
    private final MensajeriaPublicador mensajeria;
    private final TransactionTemplate transacciones;
    private final SecureRandom random = new SecureRandom();

    public EnvioServicio(
            EnvioRepositorio repositorio,
            RegistroAuditoriaRepositorio registros,
            CatalogoCliente catalogoCliente,
            EnvioEventPublisher eventPublisher,
            MensajeriaPublicador mensajeria,
            TransactionTemplate transacciones
    ) {
        this.repositorio = repositorio;
        this.registros = registros;
        this.catalogoCliente = catalogoCliente;
        this.eventPublisher = eventPublisher;
        this.mensajeria = mensajeria;
        this.transacciones = transacciones;
    }

    /**
     * La consulta HTTP de capacidad a catalog se hace antes de abrir la transacción: así no se retiene una
     * conexión de base de datos mientras se espera a otro servicio (P2-02).
     */
    public EnvioResponse crear(CrearEnvioRequest request, String token) {
        CrearEnvioRequest datos = request.normalizado();
        long serviceId = Objects.requireNonNull(datos.serviceId(), "serviceId es obligatorio");
        BigDecimal weightKg = Objects.requireNonNull(datos.weightKg(), "weightKg es obligatorio");
        BigDecimal volumeM3 = Objects.requireNonNull(datos.volumeM3(), "volumeM3 es obligatorio");
        int packagesCount = datos.packagesCount();
        Actor actor = Actor.actual();

        String serviceCode = null;
        String vehicleType = null;

        if (catalogoCliente.isHabilitado()) {
            // Validación de la regla de negocio: hay cupo en la zona. La reserva se pide al aceptar el envío.
            ResultadoCapacidad capacidad = catalogoCliente.verificarCapacidad(
                    serviceId, datos.zone(), weightKg, volumeM3, packagesCount, token
            );
            if (!capacidad.available()) {
                throw new CapacidadNoDisponibleException("Sin capacidad disponible: " + capacidad.message());
            }
            serviceCode = capacidad.serviceCode();
            vehicleType = capacidad.vehicleTypeSelected();
        }

        Envio envio = new Envio();
        envio.setTrackingCode(generarTrackingCode());
        envio.setServiceId(serviceId);
        envio.setServiceCode(serviceCode);
        envio.setZone(datos.zone());
        envio.setVehicleType(vehicleType);
        envio.setRecipientName(datos.recipientName());
        envio.setRecipientEmail(datos.recipientEmail());
        envio.setRecipientPhone(datos.recipientPhone());
        envio.setOriginAddress(datos.originAddress());
        envio.setDestinationAddress(datos.destinationAddress());
        envio.setWeightKg(weightKg);
        envio.setVolumeM3(volumeM3);
        envio.setPackagesCount(packagesCount);
        envio.setPrice(datos.price());
        envio.setStatus(EstadoEnvio.CREADO);
        envio.setCapacityStatus(EstadoCapacidad.NO_APLICA);
        envio.setOwnerOid(actor.oid());
        envio.setCustomerEmail(actor.email());

        Envio guardado = Objects.requireNonNull(
                transacciones.execute(status -> {
                    Envio persistido = repositorio.saveAndFlush(envio);
                    mensajeria.publicarEstado(persistido, actor.nombre());
                    eventPublisher.publicarCambioEstado(persistido, actor.nombre());
                    return persistido;
                })
        );
        logger.info("Envío {} creado (tracking {})", guardado.getId(), guardado.getTrackingCode());
        return EnvioResponse.desde(guardado);
    }

    @Transactional(readOnly = true)
    public EnvioResponse obtener(String id) {
        return EnvioResponse.desde(buscarVisible(id, Actor.actual()));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<EnvioResponse> listar(
            String status,
            String capacidad,
            Instant desde,
            Instant hasta,
            String texto,
            int pagina,
            int tamano
    ) {
        Actor actor = Actor.actual();
        EstadoEnvio estadoFiltro = (status != null && !status.isBlank()) ? EstadoEnvio.desde(status) : null;
        EstadoCapacidad capacidadFiltro = (capacidad != null && !capacidad.isBlank()) ? estadoCapacidad(capacidad) : null;
        Specification<Envio> filtros = EnvioFiltros.construir(
                estadoFiltro,
                capacidadFiltro,
                desde,
                hasta,
                texto,
                actor.oid(),
                actor.isSoloCliente()
        );
        Page<Envio> resultado = repositorio.findAll(
                filtros,
                PageRequest.of(
                        Math.max(pagina, 0),
                        Math.clamp(tamano, 1, MAX_TAMANO_PAGINA),
                        Sort.by(Sort.Direction.DESC, "createdAt")
                )
        );
        return new PaginaResponse<>(
                resultado.getContent().stream().map(EnvioResponse::desde).toList(),
                resultado.getNumber(),
                resultado.getSize(),
                resultado.getTotalElements(),
                resultado.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    public ResumenEnviosResponse resumen() {
        Actor actor = Actor.actual();
        boolean propios = actor.isSoloCliente();
        String dueno = actor.oid() != null ? actor.oid() : "";

        List<Object[]> filasEstado = propios ? repositorio.contarPorEstadoDe(dueno) : repositorio.contarPorEstado();
        Map<String, Long> porEstado = new LinkedHashMap<>();
        long total = 0L;
        for (Object[] fila : filasEstado) {
            long conteo = ((Number) fila[1]).longValue();
            porEstado.put(((EstadoEnvio) fila[0]).name(), conteo);
            total += conteo;
        }

        List<Object[]> filasCapacidad = propios ? repositorio.contarPorCapacidadDe(dueno) : repositorio.contarPorCapacidad();
        Map<String, Long> porCapacidad = new LinkedHashMap<>();
        for (Object[] fila : filasCapacidad) {
            porCapacidad.put(((EstadoCapacidad) fila[0]).name(), ((Number) fila[1]).longValue());
        }

        List<EnvioResponse> recientes = repositorio.findAll(
                EnvioFiltros.construir(null, null, null, null, null, actor.oid(), propios),
                PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt"))
        ).getContent().stream().map(EnvioResponse::desde).toList();

        return new ResumenEnviosResponse(total, porEstado, porCapacidad, recientes);
    }

    /** Línea de tiempo del envío según el registro de eventos RabbitMQ (roles internos, validado en el controlador). */
    @Transactional(readOnly = true)
    public Map<String, String> referenciaAuditoria(String reference) {
        Envio envio = repositorio.findById(reference).orElseGet(() ->
                repositorio.findByTrackingCodeIgnoreCase(reference)
                        .orElseThrow(() -> new EnvioNoEncontradoException("Envío no encontrado: " + reference))
        );
        return Map.of("id", envio.getId(), "trackingCode", envio.getTrackingCode());
    }

    @Transactional(readOnly = true)
    public List<RegistroAuditoriaResponse> auditoria(String id) {
        repositorio.findById(id).orElseThrow(() -> new EnvioNoEncontradoException("Envío no encontrado: " + id));
        return registros.findByShipmentIdOrderByOcurridoEnAsc(id).stream()
                .map(RegistroAuditoriaResponse::desde)
                .toList();
    }

    @Transactional
    public EnvioResponse cambiarEstado(String id, String nuevoEstadoTexto, String token) {
        Actor actor = Actor.actual();
        EstadoEnvio nuevoEstado = EstadoEnvio.desde(nuevoEstadoTexto);
        Envio envio = buscarVisible(id, actor);

        if (!envio.getStatus().puedeTransicionarA(nuevoEstado)) {
            String permitidas = envio.getStatus().transicionesPermitidas().stream()
                    .map(Enum::name)
                    .collect(Collectors.joining(", "));
            throw new TransicionInvalidaException(
                    "Transición inválida: " + envio.getStatus() + " -> " + nuevoEstado + ". "
                            + "Desde " + envio.getStatus() + " solo se permite: " + permitidas
            );
        }
        if (envio.getStatus() == EstadoEnvio.ACEPTADO
                && nuevoEstado == EstadoEnvio.EN_BODEGA
                && !envio.getCapacityStatus().isPermiteDespacho()) {
            throw new TransicionInvalidaException(envio.getCapacityStatus().motivoBloqueo());
        }

        boolean integrado = catalogoCliente.isHabilitado();
        boolean habiaCupo = envio.getCapacityStatus() == EstadoCapacidad.RESERVADA;
        String comandoReserva = null;
        envio.setStatus(nuevoEstado);
        envio.setUpdatedAt(Instant.now());
        if (nuevoEstado == EstadoEnvio.ACEPTADO && integrado) {
            comandoReserva = UUID.randomUUID().toString();
            envio.setCapacityStatus(EstadoCapacidad.PENDIENTE);
            envio.setLastReserveCommandId(comandoReserva);
        }

        // Primero se persiste el estado (con bloqueo optimista); después se publica.
        Envio guardado = repositorio.saveAndFlush(envio);

        mensajeria.publicarEstado(guardado, actor.nombre());
        eventPublisher.publicarCambioEstado(guardado, actor.nombre());
        notificarSegunEstado(guardado);
        // Los comandos de capacidad se publican al final: si falla cualquier publicación anterior, la transacción se
        // revierte antes de haber pedido o devuelto cupo, y no quedan liberaciones huérfanas (P1-04).
        if (comandoReserva != null) {
            mensajeria.solicitarReserva(guardado, comandoReserva);
        }
        if (nuevoEstado == EstadoEnvio.CANCELADO && integrado && habiaCupo) {
            mensajeria.solicitarLiberacion(guardado, IdsComando.liberacionPorCancelacion(guardado.getId()));
        }

        return EnvioResponse.desde(guardado);
    }

    /** Vuelve a pedir la reserva de un envío ACEPTADO cuya capacidad fue RECHAZADA. */
    @Transactional
    public EnvioResponse reintentarReserva(String id) {
        Envio envio = buscarVisible(id, Actor.actual());
        if (!catalogoCliente.isHabilitado()) {
            throw new TransicionInvalidaException("La integración con el catálogo está deshabilitada; no hay reserva que reintentar");
        }
        if (envio.getStatus() != EstadoEnvio.ACEPTADO || envio.getCapacityStatus() != EstadoCapacidad.RECHAZADA) {
            throw new TransicionInvalidaException(
                    "Solo se puede reintentar la reserva de un envío ACEPTADO con capacidad RECHAZADA "
                            + "(estado " + envio.getStatus() + ", capacidad " + envio.getCapacityStatus() + ")"
            );
        }
        String comandoReserva = UUID.randomUUID().toString();
        envio.setCapacityStatus(EstadoCapacidad.PENDIENTE);
        envio.setLastReserveCommandId(comandoReserva);
        envio.setUpdatedAt(Instant.now());
        Envio guardado = repositorio.saveAndFlush(envio);
        mensajeria.solicitarReserva(guardado, comandoReserva);
        return EnvioResponse.desde(guardado);
    }

    private void notificarSegunEstado(Envio envio) {
        switch (envio.getStatus()) {
            case ACEPTADO -> mensajeria.enviarEmailEstado(
                    envio,
                    "Tu envío " + envio.getTrackingCode() + " fue aceptado",
                    "Hemos aceptado tu envío " + envio.getTrackingCode() + ". Pronto será preparado en bodega."
            );
            case EN_BODEGA -> mensajeria.generarTicketBodega(envio);
            case EN_RUTA -> {
                mensajeria.generarEtiqueta(envio);
                mensajeria.enviarEmailEstado(
                        envio,
                        "Tu envío " + envio.getTrackingCode() + " está en ruta",
                        "Tu envío " + envio.getTrackingCode() + " está en ruta hacia " + envio.getDestinationAddress() + "."
                );
            }
            case ENTREGADO -> mensajeria.enviarEmailEstado(
                    envio,
                    "Tu envío " + envio.getTrackingCode() + " fue entregado",
                    "Tu envío " + envio.getTrackingCode() + " fue entregado a " + envio.getRecipientName() + "."
            );
            default -> {
            }
        }
    }

    /** Un cliente que no es dueño recibe el mismo 404 que un envío inexistente: no se revela que existe. */
    private Envio buscarVisible(String id, Actor actor) {
        Envio envio = repositorio.findById(id)
                .orElseThrow(() -> new EnvioNoEncontradoException("Envío no encontrado: " + id));
        if (actor.isSoloCliente() && (actor.oid() == null || !actor.oid().equals(envio.getOwnerOid()))) {
            throw new EnvioNoEncontradoException("Envío no encontrado: " + id);
        }
        return envio;
    }

    private EstadoCapacidad estadoCapacidad(String valor) {
        String trimmed = valor.trim();
        for (EstadoCapacidad estado : EstadoCapacidad.values()) {
            if (estado.name().equalsIgnoreCase(trimmed)) {
                return estado;
            }
        }
        String permitidos = Arrays.stream(EstadoCapacidad.values())
                .map(Enum::name)
                .collect(Collectors.joining(", "));
        throw new IllegalArgumentException(
                "Estado de capacidad inválido: '" + valor + "'. Valores permitidos: " + permitidos
        );
    }

    private String generarTrackingCode() {
        StringBuilder sufijo = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sufijo.append(ALFABETO_TRACKING.charAt(random.nextInt(ALFABETO_TRACKING.length())));
        }
        return "RX-" + sufijo;
    }
}
