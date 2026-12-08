package com.rutaexpress.shipments;

import com.rutaexpress.shipments.configuracion.RabbitNombres;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(RabbitNombres.class)
public class MsRutaexpressShipmentsApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsRutaexpressShipmentsApplication.class, args);
    }
}
