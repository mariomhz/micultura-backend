package com.micultura.backend.importer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Invented pages with the same markup as the real sites. */
class SourceParsingTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 28);

    private static String row(String day, String time, String status) {
        return "<div class='row adt-item-performances'><div>" + day + "</div><div>Hora<br>" + time
                + "</div><div class='adt-item-season'><a class='btn' href='https://tickets.example/" + time.replace(":", "")
                + "'>" + status + " <span class='sr-only'>Ir a web</span></a></div></div>";
    }

    private static Document show(String dates, String kind, String place, String rows) {
        return Jsoup.parse("<div class='adt-item-show-dates'>" + dates + "</div>"
                + "<h1 class='adt-item-show-title'>Obra</h1><div class='adt-item-show-description'>Subtítulo</div>"
                + "<div class='adt-item-basic-content'><div class='adt-item-basic-content-title cattitle'>" + kind
                + "</div>&nbsp;" + place + "</div><div id='sinopsis'><p>Texto.</p></div>" + rows, "https://a.example/");
    }

    @Test
    void auditorioUsesNextPerformanceAndSkipsSoldOutTicketLinks() {
        ImportedEvent e = AuditorioSource.parseEvent(show(
                "sábado 26 dic 26 martes 29 dic 26 viernes 01 ene 27", "Teatro Musical/Gira", "Auditorio (Sala Sinfónica)",
                row("sábado 26 dic", "20:30", "Entradas") + row("martes 29 dic", "16:30", "Agotadas")
                        + row("viernes 01 ene", "17:00", "Entradas")), "u", TODAY).orElseThrow();

        assertThat(e.fecha()).isEqualTo("2026-12-29");
        assertThat(e.fechaFin()).isEqualTo("2027-01-01");
        assertThat(e.hora()).isEqualTo(LocalTime.of(16, 30));
        assertThat(e.agotado()).isFalse();
        assertThat(e.precio()).isNull();
        assertThat(e.enlaceCompra()).endsWith("/1700");
        assertThat(e.categoria()).isEqualTo("Teatro");
        assertThat(e.descripcion()).contains("29 dic 16:30 (agotada)").doesNotContain("26 dic");
    }

    @Test
    void auditorioSoldOutFreeAndOtherVenue() {
        ImportedEvent soldOut = AuditorioSource.parseEvent(show("sábado 18 sept 27", "Ópera/X", "Teatro Leal (Teatro Leal)",
                row("sábado 18 sept", "20:00", "AGOTADAS")), "u", TODAY).orElseThrow();
        assertThat(soldOut.fecha()).isEqualTo("2027-09-18");
        assertThat(soldOut.agotado()).isTrue();
        assertThat(soldOut.enlaceCompra()).isNull();
        assertThat(soldOut.categoria()).isEqualTo("Música");
        assertThat(soldOut.ubicacion()).isEqualTo("Teatro Leal, La Laguna");

        ImportedEvent free = AuditorioSource.parseEvent(show("lunes 04 ene 27", "Artes Escénicas/R", "Auditorio (La Salita)",
                row("lunes 04 ene", "18:00", "Libre")), "u", TODAY).orElseThrow();
        assertThat(free.precio()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(free.fechaFin()).isNull();
    }

    @Test
    void auditorioRejectsPagesItCannotMatchAndIgnoresPastShows() {
        assertThatThrownBy(() -> AuditorioSource.parseEvent(show("lunes 04 ene 27 martes 05 ene 27", "Música", "A",
                row("lunes 04 ene", "18:00", "Entradas")), "u", TODAY)).isInstanceOf(IllegalStateException.class);
        assertThat(AuditorioSource.parseEvent(show("lunes 07 dic 26", "Música", "A",
                row("lunes 07 dic", "18:00", "Entradas")), "u", TODAY)).isEmpty();
    }

    private static Document activity(String kind, String dates, String info) {
        return Jsoup.parse("<ol class='breadcrumbs'><li>actividades</li><li><a>" + kind + "</a></li></ol>"
                + "<section class='intro'><p class='date'>" + dates + "</p><h1>Título</h1><div class='two-columns'><p>Texto.</p>"
                + "<p><a class='more'>Continuar leyendo...</a></p></div></section><section class='last-info'>" + info
                + "</section>", "https://t.example/");
    }

    @Test
    void teaFilmAndExhibition() {
        ImportedEvent film = TeaSource.parseEvent(activity("Cine", "08 ene 2027 &gt; 10 ene 2027",
                "<p>08 ene 2027 &gt; 10 ene 2027. 19:00</p><p>(De martes a domingo, de 10:00 a 20:00 horas)</p>"
                        + "<p>Entrada: De pago</p><a href='https://buy.example/1'>Comprar entradas</a>"), "u", TODAY).orElseThrow();
        assertThat(film.hora()).isEqualTo(LocalTime.of(19, 0));
        assertThat(film.fechaFin()).isEqualTo("2027-01-10");
        assertThat(film.precio()).isNull();
        assertThat(film.enlaceCompra()).isEqualTo("https://buy.example/1");
        assertThat(film.descripcion()).isEqualTo("Texto.");

        ImportedEvent expo = TeaSource.parseEvent(activity("Exposición y actividades", "04 dic 2026 &gt; 28 feb 2027",
                "<p>04 dic 2026 &gt; 28 feb 2027.</p><p>Tlf: 922 (de 10:00 a 20:00 horas)</p><p>Entrada: Libre</p>"),
                "u", TODAY).orElseThrow();
        assertThat(expo.hora()).isNull();
        assertThat(expo.precio()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(expo.categoria()).isEqualTo("Arte");
    }

    @Test
    void cabildoKeepsOnlyUpcomingPublicEvents() throws Exception {
        EventSource.Result result = CabildoSportsSource.parse(new ObjectMapper().readTree("""
                {"eventos":[{"evento_nombre":"Trail","evento_url":"https://d.example/1","evento_descripcion":"D","evento_lugar":"Tenerife",
                  "municipio_nombre":null,"evento_fecha_inicio":"2027-04-08 00:00:00","evento_fecha_fin":"2027-04-10 23:59:59"},
                 {"evento_nombre":"Jornada de los XL Juegos Cabildo","evento_url":"https://d.example/2",
                  "evento_fecha_inicio":"2027-01-09 09:00:00","evento_fecha_fin":"2027-01-09 13:00:00"},
                 {"evento_nombre":"Pasado","evento_url":"https://d.example/3",
                  "evento_fecha_inicio":"2026-12-01 09:00:00","evento_fecha_fin":"2026-12-01 13:00:00"}]}"""), TODAY);

        assertThat(result.events()).singleElement().satisfies(e -> {
            assertThat(e.titulo()).isEqualTo("Trail");
            assertThat(e.hora()).isNull();
            assertThat(e.fechaFin()).isEqualTo("2027-04-10");
            assertThat(e.ubicacion()).isEqualTo("Tenerife (consultar lugar)");
        });
        assertThatThrownBy(() -> CabildoSportsSource.parse(new ObjectMapper().readTree("{\"error\":\"x\"}"), TODAY))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Document leal(String price, String endRow) {
        return Jsoup.parse("<h1 class='title'>Obra</h1><h2 class='subtitle'>Sub</h2><div class='ficha ficha-evento'>"
                + "<dl class='price'><dt>Precio:</dt><dd>" + price + "</dd></dl>"
                + "<dl class='enlace'><dd><a href='https://buy.example/1'>Venta</a></dd></dl>"
                + "<dl class='inidate'><dt>Inicio:</dt><dd><time>7 de enero de 2027</time> | <time>20:30</time></dd></dl>"
                + endRow + "</div><div class='contentblock-texto'><p>Texto.</p></div>", "https://l.example/");
    }

    @Test
    void lealReadsPricesOnlyWhenThereIsOne() {
        ImportedEvent one = TeatroLealSource.parseEvent(leal("12,50 €", ""), "u", "sgevento Musica", TODAY).orElseThrow();
        assertThat(one.precio()).isEqualByComparingTo("12.5");
        assertThat(one.fecha()).isEqualTo("2027-01-07");
        assertThat(one.hora()).isEqualTo(LocalTime.of(20, 30));
        assertThat(one.fechaFin()).isNull();
        assertThat(one.categoria()).isEqualTo("Música");
        assertThat(one.descripcion()).isEqualTo("Texto.");

        ImportedEvent several = TeatroLealSource.parseEvent(leal("30 € y 22 €",
                "<dl><dt>Finalización:</dt><dd><time>9 de enero de 2027</time></dd></dl>"), "u", "Danza", TODAY).orElseThrow();
        assertThat(several.precio()).isNull();
        assertThat(several.descripcion()).startsWith("Entradas: 30 € y 22 €.");
        assertThat(several.fechaFin()).isEqualTo("2027-01-09");
        assertThat(several.categoria()).isEqualTo("Teatro");
    }

    private static String item(int id, String area, String title, String start) {
        return "<item><guid>g" + id + "</guid><link>https://a.example/" + id + "</link><category>" + area
                + "</category><title>" + title + "</title><description>&lt;p&gt;Texto.&lt;/p&gt;</description>"
                + "<a10:link title='tickets' href='https://www.tomaticket.es/x'/><xCal:dtstart><xCal:date-time>" + start
                + "</xCal:date-time></xCal:dtstart><xCal:location>Auditorio</xCal:location></item>";
    }

    @Test
    void aronaKeepsLocalTimesAndJoinsSessions() {
        EventSource.Result result = AronaSource.parse(Jsoup.parse("<rss xmlns:xCal='x' xmlns:a10='y'><channel><title>Agenda</title>"
                + item(1, "Cultura", "Entradas Agotadas - Humor", "2027-05-22T20:30:00Z")
                + item(2, "Cultura", "Entradas Agotadas - Humor", "2027-05-22T18:00:00Z")
                + item(3, "Economía y Hacienda", "Pago de tasas", "2027-01-02T10:00:00Z")
                + item(4, "Deportes", "Carrera", "2026-12-01T10:00:00Z")
                + "</channel></rss>", "", org.jsoup.parser.Parser.xmlParser()), TODAY);

        assertThat(result.listedIds()).containsExactly("g1", "g2", "g3", "g4");
        assertThat(result.events()).singleElement().satisfies(e -> {
            assertThat(e.titulo()).isEqualTo("Humor");
            assertThat(e.agotado()).isTrue();
            assertThat(e.hora()).isEqualTo(LocalTime.of(18, 0));
            assertThat(e.descripcion()).endsWith("Pases: 18:00 y 20:30.");
            assertThat(e.enlaceCompra()).isEqualTo("https://www.tomaticket.es/x");
            assertThat(e.ubicacion()).isEqualTo("Auditorio, Arona");
        });
    }

    @Test
    void carnavalReadsTheDataInsideThePage() throws Exception {
        ImportedEvent gala = CarnavalSource.parseEvent(CarnavalSource.eventData(Jsoup.parse(
                "<script type='application/ld+json'>{\"@graph\":[]}</script><script type='application/ld+json'>"
                        + "{\"@type\":\"Event\",\"name\":\"Gala\",\"startDate\":\"2027-2-17T21:30+0:00\",\"description\":\"\\\"Gala\\\"\","
                        + "\"location\":[{\"name\":\"Recinto Ferial de Tenerife\"}]}</script>")), "u", TODAY).orElseThrow();
        assertThat(gala.fecha()).isEqualTo("2027-02-17");
        assertThat(gala.hora()).isEqualTo(LocalTime.of(21, 30));
        assertThat(gala.descripcion()).isEqualTo("Programa oficial del Carnaval de Santa Cruz de Tenerife.");
        assertThat(gala.latitud()).isNotNull();

        ImportedEvent night = CarnavalSource.parseEvent(new ObjectMapper().readTree(
                "{\"name\":\"Noche\",\"startDate\":\"2027-2-20\"}"), "u", TODAY).orElseThrow();
        assertThat(night.hora()).isNull();
        assertThat(night.ubicacion()).isEqualTo("Santa Cruz de Tenerife (consultar lugar)");

        assertThat(CarnavalSource.parseList(new ObjectMapper().readTree("""
                [{"link":"new","modified":"2026-06-23T12:00:00"},{"link":"old","modified":"2025-02-26T10:00:00"}]"""),
                TODAY)).containsExactly("new");
    }

    @Test
    void orotavaFindsPlaceAndTimeInTheText() {
        ImportedEvent e = OrotavaSource.parseEvent(Jsoup.parse("<h2 class='node-title'>«Noche de Reyes»</h2>"
                + "<div class='event-details'><div class='date'><span class='label'>Cuándo:</span><span>Mar, 5 Enero 2027</span></div></div>"
                + "<div class='body'><p>La Biblioteca Pública Municipal acogerá, a las 12:00 horas, una sesión de narración oral.</p></div>"),
                "u", TODAY).orElseThrow();
        assertThat(e.titulo()).isEqualTo("Noche de Reyes");
        assertThat(e.fecha()).isEqualTo("2027-01-05");
        assertThat(e.hora()).isEqualTo(LocalTime.NOON);
        assertThat(e.ubicacion()).isEqualTo("Biblioteca Pública Municipal, La Orotava");
        assertThat(e.categoria()).isEqualTo("Teatro");
    }
}
