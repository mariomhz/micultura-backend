package com.micultura.backend.importer;

import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Ayuntamiento de Arona: the public feed of its events calendar. */
@Component
@RequiredArgsConstructor
public class AronaSource implements EventSource {

    private static final String URL = "https://www.arona.org/DesktopModules/Agenda/Feed.ashx?format=rss";
    /** The calendar also has workshops and paperwork of other departments. */
    private static final Set<String> AREAS = Set.of("Cultura", "Fiestas", "Deportes", "Turismo");
    private static final String SOLD_OUT = "(?i)^entradas agotadas\\s*[-–:]\\s*";

    private final PageFetcher fetcher;

    @Override
    public String name() {
        return "Ayuntamiento de Arona";
    }

    @Override
    public Result fetch() throws IOException {
        return parse(Jsoup.parse(fetcher.text(URL), "", Parser.xmlParser()), LocalDate.now());
    }

    static Result parse(Document feed, LocalDate today) {
        if (feed.selectFirst("channel") == null) throw new IllegalStateException("Unexpected format: not a feed");

        // Two sessions on one day come as two entries; they are shown as one event.
        Map<String, List<Element>> sessions = new LinkedHashMap<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Element item : feed.select("item")) {
            String id = item.select("guid").text();
            if (id.isEmpty() || item.select("xCal|dtstart").isEmpty()) continue;
            ids.add(id);
            if (item.select("category").stream().map(Element::text).noneMatch(AREAS::contains)) continue;
            if (end(item).isBefore(today)) continue;
            sessions.computeIfAbsent(title(item) + "|" + start(item).toLocalDate(), k -> new ArrayList<>()).add(item);
        }

        List<ImportedEvent> events = new ArrayList<>();
        for (List<Element> items : sessions.values()) events.add(event(items));
        return new Result(events, ids);
    }

    private static ImportedEvent event(List<Element> items) {
        Element item = items.get(0);
        String title = title(item);
        Document text = Jsoup.parse(item.select("description").text());
        Element tickets = item.selectFirst("a10|link[title=tickets]");
        Set<String> areas = item.select("category").stream().map(Element::text).collect(Collectors.toSet());
        List<LocalTime> times = items.stream().map(i -> start(i).toLocalTime()).distinct().sorted().toList();
        LocalDate date = start(item).toLocalDate();
        LocalDate end = end(item);

        String description = SpanishText.excerpt(text.text());
        if (times.size() > 1) {
            description += " Pases: " + times.stream().map(LocalTime::toString).collect(Collectors.joining(" y ")) + ".";
        }
        String place = item.select("xCal|location").text().trim();
        boolean pescadora = place.contains("Plaza La Pescadora");

        return ImportedEvent.builder()
                .sourceId(item.select("guid").text())
                .titulo(title)
                .descripcion(description)
                .fecha(date)
                // Parties that end after midnight are still one-day events.
                .fechaFin(end.isAfter(date.plusDays(1)) ? end : null)
                .hora(times.get(0).equals(LocalTime.MIDNIGHT) ? null : times.get(0))
                .ubicacion(place.isEmpty() ? "Arona (consultar lugar)" : place.contains("Arona") ? place : place + ", Arona")
                .latitud(pescadora ? 28.0506 : null)
                .longitud(pescadora ? -16.7195 : null)
                .categoria(areas.contains("Deportes") ? "Deporte"
                        : SpanishText.categoria(title, areas.contains("Cultura") ? "Teatro" : "Festival"))
                .agotado(items.stream().allMatch(i -> !i.select("title").text().equals(title(i))))
                .enlaceCompra(tickets != null ? tickets.attr("href") : null)
                .enlaceInfo(item.select("link").text())
                .build();
    }

    private static String title(Element item) {
        return item.select("title").text().trim().replaceFirst(SOLD_OUT, "");
    }

    private static LocalDateTime start(Element item) {
        return time(item.select("xCal|dtstart").text());
    }

    private static LocalDate end(Element item) {
        String end = item.select("xCal|dtend").text();
        return (end.isBlank() ? start(item) : time(end)).toLocalDate();
    }

    /** "2027-05-22T20:00:00Z": marked as UTC, but it is the local time, also in summer. */
    private static LocalDateTime time(String text) {
        return LocalDateTime.parse(text.trim().substring(0, 19));
    }
}
