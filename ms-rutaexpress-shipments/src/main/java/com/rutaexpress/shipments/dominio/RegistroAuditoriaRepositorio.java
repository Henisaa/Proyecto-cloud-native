package com.rutaexpress.shipments.dominio;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RegistroAuditoriaRepositorio extends JpaRepository<RegistroAuditoriaEnvio, String> {

    List<RegistroAuditoriaEnvio> findByShipmentIdOrderByOcurridoEnAsc(String shipmentId);
}
