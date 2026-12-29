package com.micultura.backend.importer;

import com.micultura.backend.entity.Evento;
import com.micultura.backend.repository.CategoriaRepository;
import com.micultura.backend.repository.EventoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Stores what a source returned: updates known events, adds new ones, hides cancelled ones. */
@Slf4j
@Service
@RequiredArgsConstructor
public class EventImportService {

    private static final String UNSPLASH = "https://images.unsplash.com/photo-%s?w=800&q=80";

    /** Stock pictures: the venues' own photos are copyrighted. */
    private static final Map<String, List<String>> IMAGES = Map.of(
            "Música", List.of("1465847899084-d164df4dedc6", "1507838153414-b4b713384a76"),
            "Teatro", List.of("1503095396549-807759245b35", "1518834107812-67b0b7c58434"),
            "Arte", List.of("1518998053901-5348d3961a04", "1536924940846-227afb31e2a5"),
            "Cine", List.of("1489599849927-2ee91cede3ba", "1485846234645-a62644f84728"),
            "Deporte", List.of("1552674605-db6ffd4facb5", "1461896836934-ffe607ba8211"),
            "Festival", List.of("1514525253161-7a46d19cd819")
    );

    private final EventoRepository eventoRepository;
    private final CategoriaRepository categoriaRepository;

    @Transactional
    public void store(String source, EventSource.Result result) {
        Map<String, Evento> known = eventoRepository.findByFuente(source).stream()
                .collect(Collectors.toMap(Evento::getFuenteId, Function.identity()));
        Instant now = Instant.now();
        int added = 0;

        for (ImportedEvent in : result.events()) {
            if (in.titulo() == null || in.titulo().isBlank()) {
                log.warn("Skipping event without title: {}", in.sourceId());
                continue;
            }
            Evento e = known.get(in.sourceId());
            if (e == null) {
                // The same show can be listed by its venue and by its organiser.
                if (eventoRepository.existsByFuenteNotAndFechaAndTituloIgnoreCaseAndActivoTrue(
                        source, in.fecha(), in.titulo())) continue;
                e = Evento.builder().fuente(source).fuenteId(in.sourceId()).build();
                added++;
            } else if (Boolean.TRUE.equals(e.getImportRetirado())) {
                e.setActivo(true);
                e.setImportRetirado(false);
            }
            copy(in, e);
            e.setImportadoEn(now);
            eventoRepository.save(e);
        }

        int hidden = hideUnlisted(source, known, result);
        log.info("{}: {} events read, {} new, {} hidden", source, result.events().size(), added, hidden);
    }

    /** An upcoming event its organiser no longer lists has most likely been cancelled. */
    private int hideUnlisted(String source, Map<String, Evento> known, EventSource.Result result) {
        LocalDate today = LocalDate.now();
        List<Evento> upcoming = known.values().stream()
                .filter(Evento::isActivo)
                .filter(e -> !(e.getFechaFin() != null ? e.getFechaFin() : e.getFecha()).isBefore(today))
                .toList();
        List<Evento> missing = upcoming.stream()
                .filter(e -> !result.listedIds().contains(e.getFuenteId()))
                .toList();

        // Losing most of them at once means the page changed, not mass cancellations.
        if (missing.size() * 2 > upcoming.size()) {
            log.warn("{}: {} of {} upcoming events are no longer listed; keeping them",
                    source, missing.size(), upcoming.size());
            return 0;
        }
        for (Evento e : missing) {
            e.setActivo(false);
            e.setImportRetirado(true);
        }
        eventoRepository.saveAll(missing);
        return missing.size();
    }

    private void copy(ImportedEvent in, Evento e) {
        e.setTitulo(in.titulo().length() > 200 ? in.titulo().substring(0, 199) + "…" : in.titulo());
        e.setDescripcion(in.descripcion() == null || in.descripcion().isBlank() ? in.titulo() : in.descripcion());
        e.setFecha(in.fecha());
        e.setFechaFin(in.fechaFin());
        e.setHora(in.hora());
        e.setUbicacion(in.ubicacion().length() > 255 ? in.ubicacion().substring(0, 255) : in.ubicacion());
        e.setLatitud(in.latitud());
        e.setLongitud(in.longitud());
        e.setCategoria(categoriaRepository.findByNombre(in.categoria())
                .orElseThrow(() -> new IllegalStateException("Missing category " + in.categoria())));
        e.setPrecio(in.precio());
        e.setAgotado(in.agotado());
        // Free shows often "sell tickets" on the page itself, which is no booking link.
        e.setEnlaceCompra(Objects.equals(in.enlaceCompra(), in.enlaceInfo()) ? null : webLink(in.enlaceCompra()));
        e.setEnlaceInfo(webLink(in.enlaceInfo()));

        List<String> images = IMAGES.get(in.categoria());
        e.setImagenUrl(UNSPLASH.formatted(images.get(Math.floorMod(in.sourceId().hashCode(), images.size()))));
    }

    /** Links come from other sites, so only plain web addresses are accepted. */
    private static String webLink(String url) {
        return url != null && url.matches("https?://.+") && url.length() <= 500 ? url : null;
    }
}
