package com.micultura.backend.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Sports agenda published by the Cabildo as open data (CC BY). */
@Component
@RequiredArgsConstructor
public class CabildoSportsSource implements EventSource {

    private static final String URL = "https://datos.tenerife.es/ckan/dataset/"
            + "6cde1436-8d6f-4cf6-b5a5-c32c8a738478/resource/de1231c0-957a-4ad0-8b7b-19d6b1bfced6/"
            + "download/agenda-de-eventos-deportivos-en-tenerife.json";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PageFetcher fetcher;
    private final ObjectMapper objectMapper;

    @Override
    public String name() {
        return "Cabildo de Tenerife (datos abiertos, CC BY)";
    }

    @Override
    public Result fetch() throws IOException {
        return parse(objectMapper.readTree(fetcher.text(URL)), LocalDate.now());
    }

    static Result parse(JsonNode root, LocalDate today) {
        // The list comes wrapped in an object; its key is not documented.
        JsonNode rows = root;
        for (JsonNode child : root) {
            if (child.isArray()) rows = child;
        }
        if (!rows.isArray() || rows.isEmpty()) {
            throw new IllegalStateException("Unexpected format: no list of events");
        }

        List<ImportedEvent> events = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            String title = text(row, "evento_nombre");
            String url = text(row, "evento_url");
            String startText = text(row, "evento_fecha_inicio");
            // "Juegos Cabildo" are school league fixtures, not open to join.
            if (title.isEmpty() || url.isEmpty() || startText.isEmpty() || title.contains("Juegos Cabildo")) continue;

            LocalDateTime start = LocalDateTime.parse(startText, DATE_TIME);
            String endText = text(row, "evento_fecha_fin");
            LocalDate end = endText.isEmpty()
                    ? start.toLocalDate() : LocalDateTime.parse(endText, DATE_TIME).toLocalDate();
            if (end.isBefore(today) || !ids.add(url)) continue;

            String description = text(row, "evento_descripcion");
            events.add(ImportedEvent.builder()
                    .sourceId(url)
                    .titulo(title)
                    .descripcion(description.isEmpty() ? title : SpanishText.excerpt(description))
                    .fecha(start.toLocalDate())
                    .fechaFin(end.isAfter(start.toLocalDate()) ? end : null)
                    // The dataset uses midnight for "time not set".
                    .hora(start.toLocalTime().equals(LocalTime.MIDNIGHT) ? null : start.toLocalTime())
                    .ubicacion(place(text(row, "evento_lugar"), text(row, "municipio_nombre")))
                    .categoria("Deporte")
                    .enlaceInfo(url)
                    .build());
        }
        return new Result(events, ids);
    }

    private static String place(String lugar, String municipio) {
        if (lugar.isEmpty() || lugar.equals("Tenerife") || lugar.equalsIgnoreCase("Por determinar")) {
            return municipio.isEmpty() ? "Tenerife (consultar lugar)" : municipio;
        }
        return municipio.isEmpty() ? lugar : lugar + ", " + municipio;
    }

    /** Some fields contain HTML entities or tags. */
    private static String text(JsonNode row, String field) {
        JsonNode value = row.path(field);
        return value.isTextual() ? Jsoup.parse(value.asText()).text().trim() : "";
    }
}
