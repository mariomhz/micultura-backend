package com.micultura.backend.importer;

import com.micultura.backend.repository.EventoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Refreshes each source about once a day. Free hosting sleeps and restarts, so
 * a fixed time of day could be missed: instead it checks shortly after every
 * start, and hourly while awake, whether a source is due.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.import.enabled", havingValue = "true", matchIfMissing = true)
public class ImportScheduler {

    private static final Duration MAX_AGE = Duration.ofHours(20);

    private final List<EventSource> sources;
    private final EventImportService importService;
    private final EventoRepository eventoRepository;

    @Scheduled(initialDelay = 5_000, fixedDelay = 3_600_000)
    public void refreshStaleSources() {
        for (EventSource source : sources) {
            try {
                boolean fresh = eventoRepository.findLastImport(source.name())
                        .filter(last -> last.isAfter(Instant.now().minus(MAX_AGE)))
                        .isPresent();
                if (!fresh) {
                    importService.store(source.name(), source.fetch());
                }
            } catch (Exception e) {
                // One source being down must not stop the others; stored events stay.
                log.warn("Import from {} failed", source.name(), e);
            }
        }
    }
}
