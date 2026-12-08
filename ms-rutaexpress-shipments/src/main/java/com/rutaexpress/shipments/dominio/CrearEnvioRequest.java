package com.rutaexpress.shipments.dominio;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Los límites replican las columnas de tb_shipments: un valor fuera de rango responde 400 con un mensaje claro
 * y no un 500 de Oracle. Los campos de texto opcionales vacíos se tratan como nulos.
 */
public record CrearEnvioRequest(
        @NotNull(message = "serviceId es obligatorio")
        @Positive(message = "serviceId debe ser positivo")
        Long serviceId,

        @NotBlank(message = "zone es obligatoria")
        @Pattern(regexp = ZONAS_VALIDAS, message = "zone debe ser una de: URBAN_CENTER, URBAN_PERIPHERY, RURAL, INTERURBAN")
        String zone,

        @Min(value = 1, message = "packagesCount debe ser al menos 1")
        @Max(value = 99_999, message = "packagesCount no puede superar 99.999")
        Integer packagesCount,

        @NotNull(message = "weightKg es obligatorio")
        @Positive(message = "weightKg debe ser positivo")
        @Digits(integer = 8, fraction = 2, message = "weightKg admite hasta 8 enteros y 2 decimales")
        BigDecimal weightKg,

        @NotNull(message = "volumeM3 es obligatorio")
        @Positive(message = "volumeM3 debe ser positivo")
        @Digits(integer = 7, fraction = 3, message = "volumeM3 admite hasta 7 enteros y 3 decimales")
        BigDecimal volumeM3,

        @NotBlank(message = "recipientName es obligatorio")
        @Size(max = 120, message = "recipientName admite hasta 120 caracteres")
        String recipientName,

        @Email(message = "recipientEmail debe ser un correo válido")
        @Size(max = 120, message = "recipientEmail admite hasta 120 caracteres")
        String recipientEmail,

        @Size(max = 30, message = "recipientPhone admite hasta 30 caracteres")
        String recipientPhone,

        @NotBlank(message = "originAddress es obligatoria")
        @Size(max = 250, message = "originAddress admite hasta 250 caracteres")
        String originAddress,

        @NotBlank(message = "destinationAddress es obligatoria")
        @Size(max = 250, message = "destinationAddress admite hasta 250 caracteres")
        String destinationAddress,

        @DecimalMin(value = "0.00", message = "price no puede ser negativo")
        @Digits(integer = 10, fraction = 2, message = "price admite hasta 10 enteros y 2 decimales")
        BigDecimal price
) {
    /** Zonas válidas del catálogo. Cualquier otro valor se rechaza con 400 en vez de llegar al catálogo. */
    public static final String ZONAS_VALIDAS = "URBAN_CENTER|URBAN_PERIPHERY|RURAL|INTERURBAN";

    public CrearEnvioRequest {
        zone = zone != null ? zone : "";
        packagesCount = packagesCount != null ? packagesCount : 1;
        recipientName = recipientName != null ? recipientName : "";
        originAddress = originAddress != null ? originAddress : "";
        destinationAddress = destinationAddress != null ? destinationAddress : "";
    }

    /** Cadenas vacías -> nulo, para que "" no se confunda con un correo o teléfono informado. */
    public CrearEnvioRequest normalizado() {
        String email = recipientEmail != null ? recipientEmail.trim() : null;
        if (email != null && email.isEmpty()) {
            email = null;
        }
        String phone = recipientPhone != null ? recipientPhone.trim() : null;
        if (phone != null && phone.isEmpty()) {
            phone = null;
        }
        return new CrearEnvioRequest(
                serviceId,
                zone,
                packagesCount,
                weightKg,
                volumeM3,
                recipientName.trim(),
                email,
                phone,
                originAddress.trim(),
                destinationAddress.trim(),
                price
        );
    }
}
