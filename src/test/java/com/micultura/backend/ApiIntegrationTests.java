package com.micultura.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.micultura.backend.entity.Evento;
import com.micultura.backend.repository.CategoriaRepository;
import com.micultura.backend.repository.EventoRepository;
import com.micultura.backend.security.JwtService;
import com.micultura.backend.service.GeminiService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiIntegrationTests {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwtService;
    @MockBean GeminiService geminiService;
    @Autowired EventoRepository eventos;
    @Autowired CategoriaRepository categorias;

    @BeforeEach
    void createEvents() {
        for (int i = 1; i <= 5; i++) {
            save("Evento " + i, i, null);
        }
        save("Festival de Jazz", 6, null);
    }

    private Evento save(String titulo, int startsInDays, Integer endsInDays) {
        LocalDate today = LocalDate.now();
        return eventos.saveAndFlush(Evento.builder()
                .titulo(titulo).descripcion("d").ubicacion("u")
                .fecha(today.plusDays(startsInDays))
                .fechaFin(endsInDays == null ? null : today.plusDays(endsInDays))
                .categoria(categorias.findByNombre("Música").orElseThrow())
                .build());
    }

    private String bearer(String email, String rol) {
        return "Bearer " + jwtService.generateToken(email, Map.of("rol", rol));
    }

    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder req, String content) {
        return req.contentType(MediaType.APPLICATION_JSON).content(content);
    }

    private JsonNode register(String email) throws Exception {
        return json.readTree(mvc.perform(body(post("/api/auth/register"),
                        "{\"nombre\":\"Ana\",\"email\":\"" + email + "\",\"password\":\"password1\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    private static String login(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"password1\"}";
    }

    private long firstCategoryId() throws Exception {
        return json.readTree(mvc.perform(get("/api/categories")).andReturn()
                .getResponse().getContentAsString()).get(0).get("id").asLong();
    }

    private String event(String titulo, String precio) throws Exception {
        return json.writeValueAsString(Map.of(
                "titulo", titulo, "descripcion", "d", "ubicacion", "u",
                "fecha", LocalDate.now().plusDays(2).toString(),
                "categoriaId", firstCategoryId(), "precio", precio));
    }

    @Test
    void listsEventsWithFilters() throws Exception {
        mvc.perform(get("/api/events").param("search", "JAZZ").param("sort", "precio,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].categoria.nombre").exists());
    }

    @Test
    void runningExhibitionsAreListedUntilTheirLastDay() throws Exception {
        save("Expo abierta", -10, 0);
        save("Expo terminada", -10, -1);
        mvc.perform(get("/api/events").param("search", "Expo"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].titulo").value("Expo abierta"))
                .andExpect(jsonPath("$.content[0].fechaFin").value(LocalDate.now().toString()));
    }

    @Test
    void unknownPriceIsNullAndNeverCountsAsFree() throws Exception {
        mvc.perform(get("/api/events").param("search", "Jazz"))
                .andExpect(jsonPath("$.content[0].precio").isEmpty());
        mvc.perform(get("/api/events").param("search", "Jazz").param("precioMax", "0"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    // ── Error handling ──────────────────────────────────────────────────

    @Test
    void anonymousRequestGetsJson401() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void nonAdminCannotCreateEvents() throws Exception {
        mvc.perform(body(post("/api/events"), event("t", "1"))
                        .header("Authorization", bearer("u@example.com", "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(body(post("/api/auth/login"), "{oops")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/events/abc", "/api/events?fechaDesde=nope", "/api/events?category=x"})
    void badParametersAre400(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/events?page=-1", "/api/events?size=0", "/api/events?size=-5"})
    void outOfRangePagingIsClamped(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isOk());
    }

    @Test
    void unknownPathIs404AndWrongMethodIs405() throws Exception {
        String token = bearer("u@example.com", "USER");
        mvc.perform(get("/api/nope").header("Authorization", token)).andExpect(status().isNotFound());
        mvc.perform(patch("/api/events").header("Authorization", token))
                .andExpect(status().isMethodNotAllowed());
    }

    // ── Events admin ────────────────────────────────────────────────────

    @Test
    void adminCanCreateUpdateAndDelete() throws Exception {
        String admin = bearer("admin@example.com", "ADMIN");
        long id = json.readTree(mvc.perform(body(post("/api/events"), event("Nuevo", "5"))
                        .header("Authorization", admin))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(body(put("/api/events/" + id), event("Cambiado", "6")).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.titulo").value("Cambiado"));
        mvc.perform(delete("/api/events/" + id).header("Authorization", admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/events/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void valuesTooBigForTheColumnsAre400() throws Exception {
        String admin = bearer("admin@example.com", "ADMIN");
        mvc.perform(body(post("/api/events"), event("x".repeat(201), "5")).header("Authorization", admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.titulo").exists());
        mvc.perform(body(post("/api/events"), event("t", "1000000")).header("Authorization", admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.precio").exists());
    }

    // ── Accounts ────────────────────────────────────────────────────────

    @Test
    void emailIsCaseInsensitive() throws Exception {
        register("Ana@Example.com");
        mvc.perform(body(post("/api/auth/login"), login("ana@example.com"))).andExpect(status().isOk());
        mvc.perform(body(post("/api/auth/login"), login("ANA@example.com"))).andExpect(status().isOk());
        mvc.perform(body(post("/api/auth/register"),
                        "{\"nombre\":\"B\",\"email\":\"ana@example.com\",\"password\":\"password1\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void canLogInWithTheEmailTypedInTheProfileForm() throws Exception {
        String token = register("old@example.com").get("token").asText();
        mvc.perform(body(put("/api/users/me"), "{\"email\":\"New@Example.com\"}")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        mvc.perform(body(post("/api/auth/login"), login("New@Example.com"))).andExpect(status().isOk());
    }

    @Test
    void refreshTokenRotatesAndLogoutRevokes() throws Exception {
        register("r@example.com");
        Cookie first = mvc.perform(body(post("/api/auth/login"), login("r@example.com")))
                .andReturn().getResponse().getCookie("mc_refresh");
        Cookie second = mvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("mc_refresh");
        mvc.perform(post("/api/auth/refresh").cookie(first)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/logout").cookie(second)).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/refresh").cookie(second)).andExpect(status().isUnauthorized());
    }

    @Test
    void savesListsAndRemovesEvents() throws Exception {
        String token = "Bearer " + register("s@example.com").get("token").asText();
        long id = json.readTree(mvc.perform(get("/api/events")).andReturn()
                .getResponse().getContentAsString()).at("/content/0/id").asLong();
        String url = "/api/users/me/saved/" + id;
        mvc.perform(post(url).header("Authorization", token)).andExpect(status().isCreated());
        mvc.perform(post(url).header("Authorization", token)).andExpect(status().isCreated());
        mvc.perform(get("/api/users/me/saved").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(delete(url).header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get(url).header("Authorization", token)).andExpect(jsonPath("$.saved").value(false));
    }

    // ── AI search ───────────────────────────────────────────────────────

    @Test
    void aiSearchKeepsRelevanceOrder() throws Exception {
        JsonNode events = json.readTree(mvc.perform(get("/api/events")).andReturn()
                .getResponse().getContentAsString()).get("content");
        long earlier = events.get(0).get("id").asLong();
        long later = events.get(3).get("id").asLong();
        when(geminiService.generateJson(anyString()))
                .thenReturn("{\"eventIds\":[" + later + "," + earlier + "],\"reasoning\":\"ok\"}");
        mvc.perform(body(post("/api/search/ai"), "{\"query\":\"algo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].id").value(later))
                .andExpect(jsonPath("$.events[1].id").value(earlier));
    }
}
