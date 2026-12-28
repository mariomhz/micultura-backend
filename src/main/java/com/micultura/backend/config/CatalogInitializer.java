package com.micultura.backend.config;

import com.micultura.backend.entity.Categoria;
import com.micultura.backend.repository.CategoriaRepository;
import com.micultura.backend.repository.EventoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Makes sure the categories exist and hides the invented sample events that
 * early versions seeded. Real events come from the importer package.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogInitializer implements CommandLineRunner {

    private static final List<Categoria> CATEGORIAS = List.of(
            categoria("Música", "Conciertos, ópera y actuaciones musicales en vivo", "🎵"),
            categoria("Teatro", "Obras de teatro, danza y artes escénicas", "🎭"),
            categoria("Arte", "Exposiciones, galerías y artes visuales", "🎨"),
            categoria("Festival", "Festivales culturales, populares y de calle", "🎪"),
            categoria("Cine", "Proyecciones, ciclos de cine y festivales audiovisuales", "🎬"),
            categoria("Gastronomía", "Ferias gastronómicas, catas y mercados de productos", "🍽️"),
            categoria("Deporte", "Carreras, travesías y otros eventos deportivos abiertos", "🏃")
    );

    private final CategoriaRepository categoriaRepository;
    private final EventoRepository eventoRepository;

    @Override
    public void run(String... args) throws IOException {
        for (Categoria c : CATEGORIAS) {
            if (!categoriaRepository.existsByNombre(c.getNombre())) {
                categoriaRepository.save(categoria(c.getNombre(), c.getDescripcion(), c.getIcono()));
            }
        }

        List<String> titles = new ClassPathResource("sample-event-titles.txt")
                .getContentAsString(StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank())
                .toList();
        int hidden = eventoRepository.hideSampleEvents(titles);
        if (hidden > 0) {
            log.info("Hid {} sample events.", hidden);
        }
    }

    private static Categoria categoria(String nombre, String descripcion, String icono) {
        return Categoria.builder().nombre(nombre).descripcion(descripcion).icono(icono).build();
    }
}
