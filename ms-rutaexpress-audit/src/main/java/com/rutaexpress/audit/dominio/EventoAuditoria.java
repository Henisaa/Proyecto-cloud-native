package com.rutaexpress.audit.dominio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "AUDITORIA_EVENTOS")
public class EventoAuditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "id_entidad", nullable = false, length = 100)
    private String idEntidad;

    @Column(name = "tipo_entidad", nullable = false, length = 50)
    private String tipoEntidad;

    @Column(name = "tipo_evento", nullable = false, length = 50)
    private String tipoEvento;

    @Column(name = "origen", length = 50)
    private String origen;

    @Lob
    @Column(name = "datos_payload", nullable = false)
    private String datosPayload;

    @Column(name = "usuario_responsable", length = 100)
    private String usuarioResponsable;

    @Column(name = "fecha_evento", nullable = false)
    private Instant fechaEvento = Instant.now();

    @Column(name = "event_id", unique = true, length = 100)
    private String eventId;

    public EventoAuditoria() {
    }

    public EventoAuditoria(
            Long id,
            String idEntidad,
            String tipoEntidad,
            String tipoEvento,
            String origen,
            String datosPayload,
            String usuarioResponsable,
            Instant fechaEvento,
            String eventId
    ) {
        this.id = id;
        this.idEntidad = idEntidad;
        this.tipoEntidad = tipoEntidad;
        this.tipoEvento = tipoEvento;
        this.origen = origen;
        this.datosPayload = datosPayload;
        this.usuarioResponsable = usuarioResponsable;
        this.fechaEvento = fechaEvento != null ? fechaEvento : Instant.now();
        this.eventId = eventId;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getIdEntidad() {
        return idEntidad;
    }

    public void setIdEntidad(String idEntidad) {
        this.idEntidad = idEntidad;
    }

    public String getTipoEntidad() {
        return tipoEntidad;
    }

    public void setTipoEntidad(String tipoEntidad) {
        this.tipoEntidad = tipoEntidad;
    }

    public String getTipoEvento() {
        return tipoEvento;
    }

    public void setTipoEvento(String tipoEvento) {
        this.tipoEvento = tipoEvento;
    }

    public String getOrigen() {
        return origen;
    }

    public void setOrigen(String origen) {
        this.origen = origen;
    }

    public String getDatosPayload() {
        return datosPayload;
    }

    public void setDatosPayload(String datosPayload) {
        this.datosPayload = datosPayload;
    }

    public String getUsuarioResponsable() {
        return usuarioResponsable;
    }

    public void setUsuarioResponsable(String usuarioResponsable) {
        this.usuarioResponsable = usuarioResponsable;
    }

    public Instant getFechaEvento() {
        return fechaEvento;
    }

    public void setFechaEvento(Instant fechaEvento) {
        this.fechaEvento = fechaEvento;
    }

    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }
}
