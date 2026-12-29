package com.micultura.backend.importer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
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

/** Ayuntamiento de La Orotava: its events page plus one page per event. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrotavaSource implements EventSource {

    private static final String LIST_URL = "https://www.laorotava.es/es/agenda";
    /** "a las 12:00 horas", "a partir de las 22:30 horas", "de 17:00 a 21:00" */
    private static final Pattern TIME = Pattern.compile("\\b(?:las|de)\\s+(\\d{1,2})[:.](\\d{2})\\b");
    private static final String LIBRARY = "Biblioteca Pública Municipal";

    private final PageFetcher fetcher;

    @Override
    public String name() {
        return "Ayuntamiento de La Orotava";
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
        return page.select(".node--type-evento h4 a[href]").stream()
                .map(a -> a.absUrl("href"))
                .filter(url -> url.contains("/es/agenda/"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    static Optional<ImportedEvent> parseEvent(Document page, String url, LocalDate today) {
        List<LocalDate> dates = SpanishText.dates(page.select(".event-details .date").text());
        if (dates.isEmpty()) throw new IllegalStateException("no date found");
        LocalDate start = dates.get(0);
        LocalDate end = dates.get(dates.size() - 1);
        if (end.isBefore(today)) return Optional.empty();

        String title = page.select("h2.node-title").text().replaceAll("^«([^«»]*)»$", "$1").trim();
        String body = page.select(".event-details ~ .body").text();
        String place = page.select(".event-details .place span:not(.label)").text().trim();
        if (place.isEmpty() && body.contains(LIBRARY)) place = LIBRARY;
        Matcher time = TIME.matcher(body);

        return Optional.of(ImportedEvent.builder()
                .sourceId(url)
                .titulo(title)
                .descripcion(SpanishText.excerpt(body))
                .fecha(start)
                .fechaFin(end.equals(start) ? null : end)
                .hora(time.find()
                        ? LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2))) : null)
                .ubicacion(place.isEmpty() ? "La Orotava (consultar lugar)"
                        : place.contains("La Orotava") ? place : place + ", La Orotava")
                .categoria(SpanishText.categoria(title, body.contains("narración oral") ? "Teatro" : "Festival"))
                .enlaceInfo(url)
                .build());
    }
}
