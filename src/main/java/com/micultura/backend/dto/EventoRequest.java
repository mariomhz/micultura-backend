package com.micultura.backend.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

public record EventoRequest(

        @NotBlank(message = "El título es obligatorio")
        @Size(max = 200, message = "El título no puede superar los 200 caracteres")
        String titulo,

        @NotBlank(message = "La descripción es obligatoria")
        String descripcion,

        @NotNull(message = "La fecha es obligatoria")
        LocalDate fecha,

        LocalTime hora,

        @NotBlank(message = "La ubicación es obligatoria")
        @Size(max = 255, message = "La ubicación no puede superar los 255 caracteres")
        String ubicacion,

        Double latitud,
        Double longitud,

        @NotNull(message = "La categoría es obligatoria")
        Long categoriaId,

        @Size(max = 500, message = "La URL de la imagen es demasiado larga")
        String imagenUrl,

        @NotNull(message = "El precio es obligatorio")
        @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
        @Digits(integer = 6, fraction = 2, message = "El precio admite hasta 6 cifras enteras y 2 decimales")
        BigDecimal precio,

        @Size(max = 500, message = "El enlace de compra es demasiado largo")
        String enlaceCompra
) {}
