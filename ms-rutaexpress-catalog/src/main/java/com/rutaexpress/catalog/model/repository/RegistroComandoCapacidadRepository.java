package com.rutaexpress.catalog.model.repository;

import com.rutaexpress.catalog.model.entity.RegistroComandoCapacidad;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RegistroComandoCapacidadRepository extends JpaRepository<RegistroComandoCapacidad, String> {

    List<RegistroComandoCapacidad> findByShipmentIdOrderByProcesadoEnAsc(String shipmentId);
}
