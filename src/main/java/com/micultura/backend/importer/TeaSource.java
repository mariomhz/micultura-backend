package com.micultura.backend.importer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** TEA Tenerife Espacio de las Artes: exhibitions, film and other activities. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeaSource implements EventSource {

    private static final String LIST_URL = "https://teatenerife.es/actividades";
    /** "08 ene 2027 > 10 ene 2027. 19:00": the year right before keeps opening hours out. */
    private static final Pattern TIME = Pattern.compile("\\d{4}\\.\\s*(\\d{1,2}):(\\d{2})");

    private final PageFetcher fetcher;

    @Override
    public String name() {
        return "TEA Tenerife Espacio de las Artes";
    }

    @Override
    public Result fetch() throws IOException {
        Set<String> urls = parseList(fetcher.html(LIST_URL));
        List<ImportedEvent> events = new ArrayList<>();
        for (String url : urls) {
            try {
                parseEvent(fetcher.html(url), url, LocalDate.now()).ifPresent(events::add);
            } catch (IOException | RuntimeException e) {
                log.warn("Skipping {}: {}", url, e.toString());
            }
        }
        return new Result(events, urls);
    }

    static Set<String> parseList(Document page) {
        return page.select(".items .item h3 a[href]").stream()
                .map(a -> a.absUrl("href"))
                .filter(url -> url.contains("/actividad/"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    static Optional<ImportedEvent> parseEvent(Document page, String url, LocalDate today) {
        List<LocalDate> dates = SpanishText.dates(page.select(".intro .date").text());
        if (dates.isEmpty()) throw new IllegalStateException("no dates found");
        LocalDate start = dates.get(0);
        LocalDate end = dates.get(dates.size() - 1);
        if (end.isBefore(today)) return Optional.empty();

        String kind = page.select(".breadcrumbs li:nth-of-type(2)").text();
        boolean film = kind.contains("Cine") || kind.contains("Proyecci");
        String info = page.select(".last-info").text();
        Matcher time = TIME.matcher(info);
        Element tickets = page.selectFirst(".last-info a:contains(Comprar entradas)");

        return Optional.of(ImportedEvent.builder()
                .sourceId(url)
                .titulo(page.select(".intro h1").text())
                .descripcion(SpanishText.excerpt(page.select(".intro .two-columns p:not(:has(a.more))").text()))
                .fecha(start)
                .fechaFin(end.equals(start) ? null : end)
                .hora(time.find()
                        ? LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2))) : null)
                .ubicacion("TEA Tenerife Espacio de las Artes, Santa Cruz de Tenerife")
                .latitud(28.4639)
                .longitud(-16.2506)
                .categoria(film ? "Cine" : "Arte")
                .precio(info.contains("Entrada: Libre") ? BigDecimal.ZERO : null)
                .enlaceCompra(tickets != null ? tickets.absUrl("href") : null)
                .enlaceInfo(url)
                .build());
    }
}
