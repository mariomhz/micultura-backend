package com.micultura.backend.importer;

import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Carnaval de Santa Cruz de Tenerife: the official programme, one page per act. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CarnavalSource implements EventSource {

    private static final String LIST_URL = "https://carnavaldetenerife.com/wp-json/wp/v2/ajde_events"
            + "?per_page=100&_fields=link,modified";
    /** "2027-2-17T21:30+0:00", or just the day. */
    private static final Pattern START =
            Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:T(\\d{1,2}):(\\d{2}))?.*");
    private static final String PROGRAMME = "Programa oficial del Carnaval de Santa Cruz de Tenerife.";
    /** The site leaves raw line breaks inside its JSON. */
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).build();

    private final PageFetcher fetcher;

    @Override
    public String name() {
        return "Carnaval de Santa Cruz de Tenerife";
    }

    @Override
    public Result fetch() throws IOException {
        Set<String> urls = parseList(JSON.readTree(fetcher.text(LIST_URL)), LocalDate.now());
        List<ImportedEvent> events = new ArrayList<>();
        for (String url : List.copyOf(urls)) {
            try {
                JsonNode data = eventData(fetcher.html(url));
                if (data.path("eventStatus").asText().endsWith("EventCancelled")) {
                    urls.remove(url);
                } else {
                    parseEvent(data, url, LocalDate.now()).ifPresent(events::add);
                }
            } catch (IOException | RuntimeException e) {
                log.warn("Skipping {}: {}", url, e.toString());
            }
        }
        return new Result(events, urls);
    }

    /** The list has no event dates, so acts untouched for a year (past editions) are left out. */
    static Set<String> parseList(JsonNode rows, LocalDate today) {
        if (!rows.isArray()) throw new IllegalStateException("Unexpected format: no list of acts");
        Set<String> urls = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            LocalDate modified = LocalDateTime.parse(row.path("modified").asText()).toLocalDate();
            if (modified.isAfter(today.minusYears(1))) urls.add(row.path("link").asText());
        }
        return urls;
    }

    static JsonNode eventData(Document page) throws IOException {
        for (Element script : page.select("script[type=application/ld+json]")) {
            JsonNode data = JSON.readTree(script.data());
            if (data.path("@type").asText().equals("Event")) return data;
        }
        throw new IllegalStateException("no event data");
    }

    static Optional<ImportedEvent> parseEvent(JsonNode data, String url, LocalDate today) {
        Matcher start = START.matcher(data.path("startDate").asText());
        if (!start.matches()) throw new IllegalStateException("no date found");
        LocalDate date = LocalDate.of(number(start, 1), number(start, 2), number(start, 3));
        if (date.isBefore(today)) return Optional.empty();
        LocalTime time = start.group(4) == null ? null : LocalTime.of(number(start, 4), number(start, 5));

        String title = plain(data.path("name").asText());
        String text = plain(data.path("description").asText()).replaceAll("^\"|\"$", "").trim();
        String place = plain(data.path("location").path(0).path("name").asText());
        double[] position = position(place);

        return Optional.of(ImportedEvent.builder()
                .sourceId(url)
                .titulo(title)
                .descripcion(text.isEmpty() || text.equalsIgnoreCase(title)
                        ? PROGRAMME : SpanishText.excerpt(text) + " " + PROGRAMME)
                .fecha(date)
                // Midnight means "time not set".
                .hora(LocalTime.MIDNIGHT.equals(time) ? null : time)
                .ubicacion(place.isEmpty()
                        ? "Santa Cruz de Tenerife (consultar lugar)" : place + ", Santa Cruz de Tenerife")
                .latitud(position != null ? position[0] : null)
                .longitud(position != null ? position[1] : null)
                .categoria("Festival")
                .enlaceInfo(url)
                .build());
    }

    private static double[] position(String place) {
        if (place.startsWith("Recinto Ferial")) return new double[] {28.4544, -16.2559};
        if (place.startsWith("Auditorio de Tenerife")) return new double[] {28.4561, -16.2512};
        if (place.startsWith("Plaza de La Candelaria")) return new double[] {28.4669, -16.2484};
        return null;
    }

    private static int number(Matcher m, int group) {
        return Integer.parseInt(m.group(group));
    }

    private static String plain(String html) {
        return Jsoup.parse(html).text().trim();
    }
}
