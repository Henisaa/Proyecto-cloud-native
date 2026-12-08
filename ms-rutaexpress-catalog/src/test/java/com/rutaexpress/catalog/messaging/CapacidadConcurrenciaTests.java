package com.rutaexpress.catalog.messaging;

import com.rutaexpress.catalog.model.enums.ServiceCategory;
import com.rutaexpress.catalog.model.enums.VehicleType;
import com.rutaexpress.catalog.model.enums.ZoneType;
import com.rutaexpress.catalog.model.repository.FleetCapacityRepository;
import com.rutaexpress.catalog.model.repository.ReservaCapacidadRepository;
import com.rutaexpress.catalog.viewmodel.request.CreateCapacityViewModel;
import com.rutaexpress.catalog.viewmodel.request.CreateServiceViewModel;
import com.rutaexpress.catalog.viewmodel.response.CapacityDetailViewModel;
import com.rutaexpress.catalog.viewmodel.response.ServiceDetailViewModel;
import com.rutaexpress.catalog.viewmodel.service.CatalogViewModelService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrencia real sobre la base (H2): dos comandos del mismo envío no pueden reservar ni liberar dos veces.
 * No es @Transactional: cada hilo confirma su propia transacción.
 */
@SpringBootTest
@ActiveProfiles("test")
class CapacidadConcurrenciaTests {

    @Autowired
    private CapacidadComandoProcesador procesador;
    @Autowired
    private CatalogViewModelService catalogo;
    @Autowired
    private FleetCapacityRepository capacidades;
    @Autowired
    private ReservaCapacidadRepository reservas;

    @Test
    @DisplayName("dos reservas simultaneas del mismo envio descuentan una sola vez")
    void dosReservasSimultaneasDelMismoEnvioDescuentanUnaSolaVez() throws Exception {
        long[] ids = crearLinea("SRV-CONC-RES");
        long servicioId = ids[0];
        long capacidadId = ids[1];
        String envio = UUID.randomUUID().toString();

        ejecutarEnParalelo(
            () -> reintentando(() -> procesador.procesar(comando(servicioId, envio, TipoComando.RESERVAR, 3))),
            () -> reintentando(() -> procesador.procesar(comando(servicioId, envio, TipoComando.RESERVAR, 3)))
        );

        assertThat(capacidades.findById(capacidadId).orElseThrow().getCurrentBookedPackages()).isEqualTo(3);
        assertThat(reservas.findById(envio)).isPresent();
    }

    @Test
    @DisplayName("dos liberaciones simultaneas del mismo envio descuentan una sola vez")
    void dosLiberacionesSimultaneasDelMismoEnvioDescuentanUnaSolaVez() throws Exception {
        long[] ids = crearLinea("SRV-CONC-REL");
        long servicioId = ids[0];
        long capacidadId = ids[1];
        String envioA = UUID.randomUUID().toString();
        String envioB = UUID.randomUUID().toString();

        procesador.procesar(comando(servicioId, envioA, TipoComando.RESERVAR, 3));
        procesador.procesar(comando(servicioId, envioB, TipoComando.RESERVAR, 2));
        assertThat(capacidades.findById(capacidadId).orElseThrow().getCurrentBookedPackages()).isEqualTo(5);

        ejecutarEnParalelo(
            () -> reintentando(() -> procesador.procesar(comando(servicioId, envioA, TipoComando.LIBERAR, 3))),
            () -> reintentando(() -> procesador.procesar(comando(servicioId, envioA, TipoComando.LIBERAR, 3)))
        );

        // Solo se devolvieron los 3 paquetes del envío A; los 2 del envío B siguen reservados.
        assertThat(capacidades.findById(capacidadId).orElseThrow().getCurrentBookedPackages()).isEqualTo(2);
    }

    private long[] crearLinea(String codigo) {
        ServiceDetailViewModel servicio = catalogo.createService(
            new CreateServiceViewModel(codigo, "Servicio " + codigo, ServiceCategory.EXPRESS)
        );
        CapacityDetailViewModel capacidad = catalogo.addCapacity(
            servicio.id(),
            new CreateCapacityViewModel(ZoneType.URBAN_CENTER, VehicleType.VAN, 50, 500.0, 20.0)
        );
        return new long[]{servicio.id(), capacidad.id()};
    }

    private ComandoCapacidad comando(long servicioId, String envio, TipoComando tipo, int paquetes) {
        return new ComandoCapacidad(
            UUID.randomUUID().toString(),
            tipo,
            envio,
            servicioId,
            ZoneType.URBAN_CENTER.name(),
            VehicleType.VAN.name(),
            paquetes,
            2.0,
            0.1
        );
    }

    /** El consumidor real reintenta los fallos recuperables (por ejemplo, la clave duplicada del perdedor de la carrera). */
    private void reintentando(Runnable accion) {
        RuntimeException ultimo = null;
        for (int i = 0; i < 3; i++) {
            try {
                accion.run();
                return;
            } catch (RuntimeException ex) {
                ultimo = ex;
            }
        }
        if (ultimo != null) {
            throw ultimo;
        }
        throw new IllegalStateException("No se ejecutó la acción");
    }

    private void ejecutarEnParalelo(Runnable... tareas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tareas.length);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<Void>> futuros = new ArrayList<>();
            for (Runnable tarea : tareas) {
                futuros.add(pool.submit(() -> {
                    salida.await();
                    tarea.run();
                    return null;
                }));
            }
            salida.countDown();
            for (Future<Void> futuro : futuros) {
                futuro.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
