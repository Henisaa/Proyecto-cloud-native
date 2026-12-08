package com.rutaexpress.audit.controlador;

import com.rutaexpress.audit.dominio.EventoAuditoria;
import com.rutaexpress.audit.repositorio.AuditoriaRepositorio;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit")
@Tag(name = "Auditoría y Línea de Tiempo", description = "Endpoints de solo lectura para auditoría y trazabilidad")
public class AuditoriaControlador {

    private final AuditoriaRepositorio auditoriaRepositorio;

    public AuditoriaControlador(AuditoriaRepositorio auditoriaRepositorio) {
        this.auditoriaRepositorio = auditoriaRepositorio;
    }

    @GetMapping
    @Operation(summary = "Listar eventos recientes de auditoría, paginados (máximo 100 por página)")
    public ResponseEntity<List<EventoAuditoria>> listarTodos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        PageRequest pagina = PageRequest.of(
                Math.max(page, 0),
                Math.clamp(size, 1, 100),
                Sort.by(Sort.Direction.DESC, "fechaEvento")
        );
        return ResponseEntity.ok(auditoriaRepositorio.findAll(pagina).getContent());
    }

    @GetMapping("/entidad/{idEntidad}")
    @Operation(summary = "Consultar el historial y timeline por identificador de entidad (ej: idEnvio)")
    public ResponseEntity<List<EventoAuditoria>> obtenerPorEntidad(@PathVariable String idEntidad) {
        return ResponseEntity.ok(auditoriaRepositorio.findByIdEntidadOrderByFechaEventoDesc(idEntidad));
    }

    @GetMapping("/tipo/{tipoEntidad}")
    @Operation(summary = "Consultar eventos por tipo de entidad")
    public ResponseEntity<List<EventoAuditoria>> obtenerPorTipo(@PathVariable String tipoEntidad) {
        return ResponseEntity.ok(auditoriaRepositorio.findByTipoEntidadOrderByFechaEventoDesc(tipoEntidad));
    }
}
