package com.rutaexpress.shipments.dominio;

import java.util.List;

/** Página de resultados: el servidor pagina (máximo 100 por página). */
public record PaginaResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
