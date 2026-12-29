package com.micultura.backend.repository;

import com.micultura.backend.entity.Evento;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface EventoRepository
        extends JpaRepository<Evento, Long>, JpaSpecificationExecutor<Evento> {

    /**
     * Eager-load the categoria association in a single join to avoid the N+1
     * select that would otherwise fire once Evento.categoria is LAZY.
     */
    @Override
    @EntityGraph(attributePaths = "categoria")
    Page<Evento> findAll(Specification<Evento> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "categoria")
    List<Evento> findAll(Specification<Evento> spec, Sort sort);

    @Override
    @EntityGraph(attributePaths = "categoria")
    Optional<Evento> findById(Long id);

    List<Evento> findByFuente(String fuente);

    boolean existsByFuenteNotAndFechaAndTituloIgnoreCaseAndActivoTrue(
            String fuente, LocalDate fecha, String titulo);

    @Query("select max(e.importadoEn) from Evento e where e.fuente = :fuente")
    Optional<Instant> findLastImport(String fuente);

    /** Hides the invented events that early versions seeded. */
    @Modifying
    @Transactional
    @Query("update Evento e set e.activo = false "
            + "where e.fuente is null and e.activo = true and e.titulo in :titulos")
    int hideSampleEvents(Collection<String> titulos);
}
