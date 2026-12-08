package com.rutaexpress.shipments.dominio;

import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Filtros del listado de envíos. Se arman con Specification para no depender de parámetros nulos en JPQL. */
public final class EnvioFiltros {

    private EnvioFiltros() {
    }

    public static Specification<Envio> construir(
            EstadoEnvio estado,
            EstadoCapacidad capacidad,
            Instant desde,
            Instant hasta,
            String texto,
            String dueno,
            boolean soloDelDueno
    ) {
        return (root, query, cb) -> {
            List<Predicate> condiciones = new ArrayList<>();
            if (estado != null) {
                condiciones.add(cb.equal(root.<EstadoEnvio>get("status"), estado));
            }
            if (capacidad != null) {
                condiciones.add(cb.equal(root.<EstadoCapacidad>get("capacityStatus"), capacidad));
            }
            if (desde != null) {
                condiciones.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), desde));
            }
            if (hasta != null) {
                condiciones.add(cb.lessThanOrEqualTo(root.<Instant>get("createdAt"), hasta));
            }
            if (texto != null && !texto.isBlank()) {
                condiciones.add(cb.like(cb.upper(root.<String>get("trackingCode")), "%" + texto.trim().toUpperCase() + "%"));
            }
            if (soloDelDueno) {
                // Un cliente sin oid identificable no coincide con ningún envío.
                condiciones.add(cb.equal(root.<String>get("ownerOid"), dueno != null ? dueno : ""));
            }
            return cb.and(condiciones.toArray(Predicate[]::new));
        };
    }
}
