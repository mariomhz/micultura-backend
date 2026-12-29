package com.micultura.backend.importer;

import com.micultura.backend.config.CatalogInitializer;
import com.micultura.backend.entity.Evento;
import com.micultura.backend.repository.CategoriaRepository;
import com.micultura.backend.repository.EventoRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EventImportServiceTests {

    private static final String SOURCE = "Fuente";

    @Autowired EventImportService service;
    @Autowired EventoRepository eventos;
    @Autowired CategoriaRepository categorias;
    @Autowired CatalogInitializer initializer;
    @Autowired EntityManager em;

    private static ImportedEvent event(String id, String titulo) {
        return ImportedEvent.builder().sourceId(id).titulo(titulo).descripcion("d").ubicacion("u").categoria("Cine")
                .fecha(LocalDate.now().plusDays(3)).enlaceInfo("https://x.example/" + id)
                .enlaceCompra("javascript:alert(1)").build();
    }

    private void store(String... ids) {
        List<ImportedEvent> events = Arrays.stream(ids).map(id -> event(id, "T" + id)).toList();
        service.store(SOURCE, new EventSource.Result(events, Set.of(ids)));
    }

    private Set<String> active() {
        return eventos.findByFuente(SOURCE).stream().filter(Evento::isActivo)
                .map(Evento::getFuenteId).collect(Collectors.toSet());
    }

    @Test
    void updatesInsteadOfDuplicating() {
        store("a");
        Long id = eventos.findByFuente(SOURCE).get(0).getId();
        service.store(SOURCE, new EventSource.Result(List.of(event("a", "Nuevo título")), Set.of("a")));

        assertThat(eventos.findByFuente(SOURCE)).singleElement().satisfies(e -> {
            assertThat(e.getId()).isEqualTo(id);
            assertThat(e.getTitulo()).isEqualTo("Nuevo título");
            assertThat(e.getEnlaceCompra()).as("unsafe link").isNull();
        });
        assertThat(eventos.findLastImport(SOURCE)).isPresent();
    }

    @Test
    void hidesUnlistedEventsAndShowsThemAgainIfTheyReturn() {
        store("a", "b", "c");
        store("a", "b");
        assertThat(active()).containsExactlyInAnyOrder("a", "b");
        store("a", "b", "c");
        assertThat(active()).containsExactlyInAnyOrder("a", "b", "c");
    }

    @Test
    void skipsShowsAnotherSourceAlreadyLists() {
        store("a");
        service.store("Otra", new EventSource.Result(List.of(event("x", "TA"), event("y", "Distinto")), Set.of("x", "y")));
        assertThat(eventos.findByFuente("Otra")).extracting(Evento::getFuenteId).containsExactly("y");
    }

    @Test
    void keepsEverythingWhenTheSourceLooksBroken() {
        store("a", "b", "c");
        store();
        assertThat(active()).hasSize(3);
    }

    @Test
    void doesNotRestoreWhatAnAdminDeleted() {
        store("a", "b", "c");
        Evento a = eventos.findByFuente(SOURCE).stream().filter(e -> e.getFuenteId().equals("a")).findFirst().orElseThrow();
        a.setActivo(false);
        store("a", "b", "c");
        assertThat(active()).containsExactlyInAnyOrder("b", "c");
    }

    @Test
    void hidesOldSampleEventsButNotAdminOnes() throws Exception {
        Evento sample = manual("Festival de Jazz del Atlántico");
        Evento admin = manual("Evento propio");
        initializer.run();
        em.clear();
        assertThat(eventos.findById(sample.getId()).orElseThrow().isActivo()).isFalse();
        assertThat(eventos.findById(admin.getId()).orElseThrow().isActivo()).isTrue();
    }

    private Evento manual(String titulo) {
        return eventos.saveAndFlush(Evento.builder().titulo(titulo).descripcion("d").ubicacion("u")
                .fecha(LocalDate.now()).categoria(categorias.findByNombre("Arte").orElseThrow()).build());
    }
}
