package com.micultura.backend.importer;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** An event as read from an official source, before it is stored. */
@Builder
public record ImportedEvent(
        String sourceId,
        String titulo,
        String descripcion,
        LocalDate fecha,
        LocalDate fechaFin,
        LocalTime hora,
        String ubicacion,
        Double latitud,
        Double longitud,
        String categoria,
        BigDecimal precio,
        boolean agotado,
        String enlaceCompra,
        String enlaceInfo
) {}
