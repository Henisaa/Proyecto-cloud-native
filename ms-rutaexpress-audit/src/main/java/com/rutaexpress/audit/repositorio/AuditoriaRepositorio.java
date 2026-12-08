package com.rutaexpress.audit.repositorio;

import com.rutaexpress.audit.dominio.EventoAuditoria;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditoriaRepositorio extends JpaRepository<EventoAuditoria, Long> {

    boolean existsByEventId(String eventId);

    List<EventoAuditoria> findByIdEntidadOrderByFechaEventoDesc(String idEntidad);

    List<EventoAuditoria> findByTipoEntidadOrderByFechaEventoDesc(String tipoEntidad);
}
