package com.micultura.backend.importer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Auditorio de Tenerife: the programme on its home page plus one page per show. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditorioSource implements EventSource {

    private static final String LIST_URL = "https://www.auditoriodetenerife.com/es/";
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMM", new Locale("es", "ES"));

    private final PageFetcher fetcher;

    @Override
    public String name() {
        return "Auditorio de Tenerife";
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
        return page.select("#events-container .adt-item-title a[href]").stream()
                .map(a -> a.absUrl("href"))
                .filter(url -> url.contains("/es/evento/"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private record Performance(LocalDate date, LocalTime time, String status, String link) {}

    static Optional<ImportedEvent> parseEvent(Document page, String url, LocalDate today) {
        // The ticket rows omit the year; the heading lists the same dates with it.
        List<LocalDate> dates = SpanishText.dates(page.select(".adt-item-show-dates").text());
        Elements rows = page.select(".adt-item-performances");
        if (dates.isEmpty() || rows.size() != dates.size()) {
            throw new IllegalStateException(dates.size() + " dates but " + rows.size() + " performances");
        }

        List<Performance> upcoming = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Element button = rows.get(i).selectFirst(".adt-item-season a");
            if (!dates.get(i).isBefore(today)) {
                upcoming.add(new Performance(
                        dates.get(i),
                        time(rows.get(i).text()),
                        button != null ? button.ownText().trim().toLowerCase(Locale.ROOT) : "",
                        button != null ? button.absUrl("href") : null));
            }
        }
        if (upcoming.isEmpty()) return Optional.empty();

        Element category = page.selectFirst(".adt-item-basic-content-title.cattitle");
        String kind = category != null ? category.text() : "";
        if (kind.startsWith("Congresos")) return Optional.empty();
        String place = category != null && category.parent() != null ? category.parent().ownText().trim() : "";

        Performance first = upcoming.get(0);
        Performance last = upcoming.get(upcoming.size() - 1);
        boolean soldOut = upcoming.stream().allMatch(p -> p.status().startsWith("agotad"));
        boolean free = upcoming.stream().allMatch(p -> p.status().startsWith("libre"));
        String ticketLink = upcoming.stream()
                .filter(p -> !p.status().startsWith("agotad"))
                .map(Performance::link)
                .findFirst().orElse(null);
        boolean teatroLeal = place.contains("Teatro Leal");

        return Optional.of(ImportedEvent.builder()
                .sourceId(url)
                .titulo(page.select("h1.adt-item-show-title").text())
                .descripcion(description(page, upcoming))
                .fecha(first.date())
                .fechaFin(last.date().equals(first.date()) ? null : last.date())
                .hora(first.time())
                .ubicacion(teatroLeal ? "Teatro Leal, La Laguna"
                        : (place.isEmpty() ? "Auditorio de Tenerife" : place) + ", Santa Cruz de Tenerife")
                .latitud(teatroLeal ? 28.4897 : 28.4561)
                .longitud(teatroLeal ? -16.3181 : -16.2512)
                .categoria(categoria(kind))
                .precio(free ? BigDecimal.ZERO : null)
                .agotado(soldOut)
                .enlaceCompra(ticketLink)
                .enlaceInfo(url)
                .build());
    }

    private static String description(Document page, List<Performance> upcoming) {
        List<String> parts = new ArrayList<>();
        String subtitle = page.select(".adt-item-show-description").text().trim();
        if (!subtitle.isEmpty()) parts.add(subtitle.endsWith(".") ? subtitle : subtitle + ".");
        String synopsis = page.select("#sinopsis p").text().trim();
        if (!synopsis.isEmpty()) parts.add(SpanishText.excerpt(synopsis));
        if (upcoming.size() > 1) {
            parts.add("Funciones: " + upcoming.stream()
                    .map(p -> DAY.format(p.date()) + (p.time() != null ? " " + p.time() : "")
                            + (p.status().startsWith("agotad") ? " (agotada)" : ""))
                    .collect(Collectors.joining(", ")) + ".");
        }
        return String.join(" ", parts);
    }

    private static LocalTime time(String text) {
        Matcher m = TIME.matcher(text);
        return m.find() ? LocalTime.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))) : null;
    }

    private static String categoria(String kind) {
        if (kind.startsWith("Música") || kind.startsWith("Ópera") || kind.startsWith("FAM")
                || kind.contains("Sinfónica")) return "Música";
        if (kind.startsWith("Otros")) return "Festival";
        return "Teatro"; // theatre, musicals, dance, performing arts, family shows
    }
}
