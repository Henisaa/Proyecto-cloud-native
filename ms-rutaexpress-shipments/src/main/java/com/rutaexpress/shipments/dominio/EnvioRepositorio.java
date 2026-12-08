package com.rutaexpress.shipments.dominio;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EnvioRepositorio extends JpaRepository<Envio, String>, JpaSpecificationExecutor<Envio> {

    Optional<Envio> findByTrackingCodeIgnoreCase(String trackingCode);

    @Query("SELECT e.status, COUNT(e) FROM Envio e GROUP BY e.status")
    List<Object[]> contarPorEstado();

    @Query("SELECT e.status, COUNT(e) FROM Envio e WHERE e.ownerOid = :owner GROUP BY e.status")
    List<Object[]> contarPorEstadoDe(@Param("owner") String owner);

    @Query("SELECT e.capacityStatus, COUNT(e) FROM Envio e GROUP BY e.capacityStatus")
    List<Object[]> contarPorCapacidad();

    @Query("SELECT e.capacityStatus, COUNT(e) FROM Envio e WHERE e.ownerOid = :owner GROUP BY e.capacityStatus")
    List<Object[]> contarPorCapacidadDe(@Param("owner") String owner);

    /** Envíos cancelados que aún tienen el cupo tomado: la compensación de la liberación se reenvía. */
    @Query("""
            SELECT e FROM Envio e
            WHERE e.status = :cancelado
              AND e.capacityStatus IN :pendientes
              AND e.updatedAt < :antesDe
            """)
    List<Envio> canceladosConCupoTomado(
            @Param("cancelado") EstadoEnvio cancelado,
            @Param("pendientes") Collection<EstadoCapacidad> pendientes,
            @Param("antesDe") Instant antesDe
    );

    /** Envíos aceptados cuya reserva no ha recibido respuesta: el comando se reenvía. */
    @Query("""
            SELECT e FROM Envio e
            WHERE e.status = :aceptado
              AND e.capacityStatus = :pendiente
              AND e.updatedAt < :antesDe
            """)
    List<Envio> reservasSinRespuesta(
            @Param("aceptado") EstadoEnvio aceptado,
            @Param("pendiente") EstadoCapacidad pendiente,
            @Param("antesDe") Instant antesDe
    );
}
