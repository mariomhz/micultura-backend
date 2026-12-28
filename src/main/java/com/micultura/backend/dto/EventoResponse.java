package com.micultura.backend.dto;

import com.micultura.backend.entity.Evento;
import com.micultura.backend.service.CategoriaService;

import java.math.BigDecimal;

public record EventoResponse(
        Long id,
        String titulo,
        String descripcion,
        String fecha,          // ISO-8601: "2026-06-15"
        String fechaFin,       // ISO-8601, null for single-day events
        String hora,           // "HH:mm" or null
        String ubicacion,
        Double latitud,
        Double longitud,
        CategoriaResponse categoria,
        String imagenUrl,
        BigDecimal precio,     // 0 = free, null = not published
        String enlaceCompra,
        boolean agotado,
        String fuente,
        String enlaceInfo
) {
    public static EventoResponse from(Evento e) {
        return new EventoResponse(
                e.getId(),
                e.getTitulo(),
                e.getDescripcion(),
                e.getFecha().toString(),
                e.getFechaFin() != null ? e.getFechaFin().toString() : null,
                e.getHora() != null ? e.getHora().toString() : null,
                e.getUbicacion(),
                e.getLatitud(),
                e.getLongitud(),
                CategoriaService.toResponse(e.getCategoria()),
                e.getImagenUrl(),
                e.getPrecio(),
                e.getEnlaceCompra(),
                Boolean.TRUE.equals(e.getAgotado()),
                e.getFuente(),
                e.getEnlaceInfo()
        );
    }
}
