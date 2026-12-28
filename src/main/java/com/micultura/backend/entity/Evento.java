package com.micultura.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "eventos", uniqueConstraints = @UniqueConstraint(
        name = "uk_eventos_fuente", columnNames = {"fuente", "fuente_id"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Evento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String titulo;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String descripcion;

    @Column(nullable = false)
    private LocalDate fecha;

    /** Last day for exhibitions and runs; null when the event is a single day. */
    private LocalDate fechaFin;

    private LocalTime hora;

    @Column(nullable = false, length = 255)
    private String ubicacion;

    private Double latitud;
    private Double longitud;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "categoria_id", nullable = false)
    private Categoria categoria;

    @Column(length = 500)
    private String imagenUrl;

    /** Zero means free; null means the organiser does not publish the price. */
    @Column(precision = 8, scale = 2)
    private BigDecimal precio;

    private Boolean agotado;

    @Column(length = 500)
    private String enlaceCompra;

    /** Official source name; null for events created by an admin. */
    @Column(length = 60)
    private String fuente;

    /** Stable identifier within the source, used to update instead of duplicate. */
    @Column(length = 300)
    private String fuenteId;

    /** Official page of the event. */
    @Column(length = 500)
    private String enlaceInfo;

    private Instant importadoEn;

    /** Hidden by the importer (not by an admin), so it may be shown again. */
    private Boolean importRetirado;

    /** Soft-delete flag: false = logically deleted */
    @Column(nullable = false)
    @Builder.Default
    private boolean activo = true;

    @Column(nullable = false, updatable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
