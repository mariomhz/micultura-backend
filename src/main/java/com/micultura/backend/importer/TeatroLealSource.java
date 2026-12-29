package com.micultura.backend.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Teatro Leal, La Laguna: the data behind its calendar plus one page per show. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TeatroLealSource implements EventSource {

    private static final String SITE = "https://www.teatroleal.es";
    private static final String LIST_URL = SITE + "/.content/sgeventcalendarjson/sgeventcalendarjson-00001.html";
    private static final Pattern TIME = Pattern.compile("\\b(\\d{1,2}):(\\d{2})\\b");
    private static final Pattern PRICE = Pattern.compile("(\\d+(?:[.,]\\d{1,2})?)\\s*€");

    private final PageFetcher fetcher;
    private final ObjectMapper objectMapper;

    @Override
    public String name() {
        return "Teatro Leal";
    }

    @Override
    public Result fetch() throws IOException {
        Map<String, String> shows = parseList(objectMapper.readTree(fetcher.text(LIST_URL)));
        List<ImportedEvent> events = new ArrayList<>();
        for (Map.Entry<String, String> show : shows.entrySet()) {
            try {
                parseEvent(fetcher.html(show.getKey()), show.getKey(), show.getValue(), LocalDate.now())
                        .ifPresent(events::add);
            } catch (IOException | RuntimeException e) {
                log.warn("Skipping {}: {}", show.getKey(), e.toString());
            }
        }
        return new Result(events, shows.keySet());
    }

    /** Page address to kind of show. A show on several days appears once per day. */
    static Map<String, String> parseList(JsonNode rows) {
        if (!rows.isArray()) throw new IllegalStateException("Unexpected format: no list of shows");
        Map<String, String> shows = new LinkedHashMap<>();
        for (JsonNode row : rows) {
            String path = row.path("url").asText();
            if (path.startsWith("/")) shows.putIfAbsent(SITE + path, row.path("type").asText());
        }
        return shows;
    }

    static Optional<ImportedEvent> parseEvent(Document page, String url, String kind, LocalDate today) {
        // The machine-readable times carry a wrong zone, so the visible text is used.
        String startText = page.select(".ficha-evento .inidate dd").text();
        List<LocalDate> starts = SpanishText.dates(startText);
        if (starts.isEmpty()) throw new IllegalStateException("no date found");
        LocalDate start = starts.get(0);
        LocalDate end = SpanishText.dates(page.select(".ficha-evento dl:contains(Finalización) dd").text())
                .stream().findFirst().filter(d -> d.isAfter(start)).orElse(start);
        if (end.isBefore(today)) return Optional.empty();

        Matcher time = TIME.matcher(startText);
        String price = page.select(".ficha-evento .price dd").text().trim();
        Element tickets = page.selectFirst(".ficha-evento .enlace a[href]");

        return Optional.of(ImportedEvent.builder()
                .sourceId(url)
                .titulo(page.select("h1.title").text())
                .descripcion(description(page, price))
                .fecha(start)
                .fechaFin(end.equals(start) ? null : end)
                .hora(time.find()
                        ? LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2))) : null)
                .ubicacion("Teatro Leal, La Laguna")
                .latitud(28.4897)
                .longitud(-16.3181)
                .categoria(kind.contains("Musica") ? "Música" : "Teatro")
                .precio(price(price))
                .enlaceCompra(tickets != null ? tickets.absUrl("href") : null)
                .enlaceInfo(url)
                .build());
    }

    private static String description(Document page, String price) {
        List<String> parts = new ArrayList<>();
        // With several prices, or none in euros, the text says what a single number cannot.
        if (!price.isEmpty() && price(price) == null) parts.add("Entradas: " + price + ".");
        String text = SpanishText.excerpt(page.select(".contentblock-texto p").text());
        parts.add(text.isEmpty() ? page.select("h2.subtitle").text() : text);
        return String.join(" ", parts).trim();
    }

    /** Only when there is one price for everyone. */
    private static BigDecimal price(String text) {
        if (text.toLowerCase().matches("(gratis|gratuit[oa]|entrada (libre|gratuita)).*")) return BigDecimal.ZERO;
        List<BigDecimal> prices = new ArrayList<>();
        Matcher m = PRICE.matcher(text);
        while (m.find()) prices.add(new BigDecimal(m.group(1).replace(',', '.')));
        return prices.size() == 1 ? prices.get(0) : null;
    }
}
