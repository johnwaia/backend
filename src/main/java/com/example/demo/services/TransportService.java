package com.example.demo.services;

import com.example.demo.config.NotFoundOnPrimException;
import com.example.demo.config.UpstreamPrimException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;

@Service
public class TransportService {

    private final WebClient webClient;
    private final ObjectMapper om;

    public TransportService(WebClient.Builder builder,
                            @Value("${prim.base-url}") String baseUrl,
                            @Value("${prim.api-key}") String apiKey) {
        this.webClient = builder
                .baseUrl(baseUrl)
                // PRIM utilise souvent "apikey" en header
                .defaultHeader("apikey", apiKey)
                .codecs(cfg -> cfg.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)) // 10 MB
                .build();
        this.om = new ObjectMapper();
    }

    /**
     * GET générique sur PRIM en poussant chaque segment de path séparément.
     */
    public Mono<JsonNode> primGetJson(String[] pathSegments, Map<String, String> query) {
        return webClient.get()
                .uri(uriBuilder -> {
                    for (String seg : pathSegments) {
                        if (seg != null && !seg.isBlank()) uriBuilder.pathSegment(seg);
                    }
                    if (query != null) query.forEach(uriBuilder::queryParam);
                    return uriBuilder.build();
                })
                .retrieve()
                // 429 → on jette une RuntimeException marquée pour activer le retry
                .onStatus(s -> s.value() == 429, resp ->
                        resp.bodyToMono(String.class).defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException("__PRIM_429__ " + body)))
                )
                .onStatus(s -> s.value() == 404, resp ->
                        resp.bodyToMono(String.class).defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new NotFoundOnPrimException(body)))
                )
                .onStatus(HttpStatusCode::is5xxServerError, resp ->
                        resp.bodyToMono(String.class).defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new UpstreamPrimException(body)))
                )
                .bodyToMono(JsonNode.class)
                // retry exponentiel léger sur 429 uniquement
                .retryWhen(
                        Retry.backoff(3, Duration.ofMillis(300))
                                .maxBackoff(Duration.ofSeconds(2))
                                .filter(ex -> ex instanceof RuntimeException &&
                                              ex.getMessage() != null &&
                                              ex.getMessage().startsWith("__PRIM_429__"))
                );
    }

    public Mono<JsonNode> departuresFromStopPointReactive(String stopPointId, int count) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("count", String.valueOf(count));
        String[] path = {"navitia", "stop_points", stopPointId, "departures"};
        return primGetJson(path, q);
    }

    public Mono<JsonNode> departuresFromStopAreaReactive(String stopAreaId, int count) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("count", String.valueOf(count));
        String[] path = {"navitia", "stop_areas", stopAreaId, "departures"};
        return primGetJson(path, q);
    }

    /**
     * Essaie stop_point, si 404 → tente stop_area.
     */
    public Mono<JsonNode> safeDepartures(String id, int count) {
        if (id.startsWith("stop_point:")) {
            return departuresFromStopPointReactive(id, count)
                    .onErrorResume(NotFoundOnPrimException.class, ex -> {
                        String area = id.replaceFirst("^stop_point:", "stop_area:");
                        return departuresFromStopAreaReactive(area, count);
                    });
        } else if (id.startsWith("stop_area:")) {
            return departuresFromStopAreaReactive(id, count);
        } else {
            // Si l'appelant envoie juste un code, tente directement en stop_area
            return departuresFromStopAreaReactive("stop_area:" + id, count);
        }
    }

    /** Variante simple pour l'auto-complétion côté front (types varargs). */
    public Mono<JsonNode> searchPlaces(String q, String... types) {
        Map<String, String> qParams = new LinkedHashMap<>();
        qParams.put("q", q);
        // Aligne avec le front : on envoie "types" en CSV
        if (types != null && types.length > 0) {
            StringBuilder csv = new StringBuilder();
            for (String t : types) {
                if (t != null && !t.isBlank()) {
                    if (!csv.isEmpty()) csv.append(',');
                    csv.append(t.trim());
                }
            }
            if (!csv.isEmpty()) qParams.put("types", csv.toString());
        }
        String[] path = {"navitia", "places"};
        return primGetJson(path, qParams)
                // Sur 404/429 épuisé → retourne un objet avec places=[]
                .onErrorResume(NotFoundOnPrimException.class, e ->
                        Mono.just(om.createObjectNode().set("places", om.createArrayNode()))
                )
                .onErrorResume(RuntimeException.class, e -> {
                    if (e.getMessage() != null && e.getMessage().startsWith("__PRIM_429__")) {
                        return Mono.just(om.createObjectNode().set("places", om.createArrayNode()));
                    }
                    return Mono.error(e);
                });
    }

    public Mono<JsonNode> stopPointsOfArea(String stopAreaId, int count) {
        Map<String, String> q = new LinkedHashMap<>();
        if (count > 0) q.put("count", String.valueOf(count));
        String[] path = {"navitia", "stop_areas", stopAreaId, "stop_points"};
        return primGetJson(path, q);
    }

    private static String normalizeCoord(String maybeCoord) {
        if (maybeCoord == null) return null;
        // si format "lon,lat" -> "lon;lat"
        if (maybeCoord.matches("^\\s*-?\\d+(?:\\.\\d+)?\\s*,\\s*-?\\d+(?:\\.\\d+)?\\s*$")) {
            return maybeCoord.replace(",", ";").replaceAll("\\s+", "");
        }
        return maybeCoord;
    }

    public Mono<JsonNode> journeys(String from, String to, Integer count, String datetime, boolean realtime) {
        Map<String, String> q = new LinkedHashMap<>();
        String fromN = normalizeCoord(from);
        String toN   = normalizeCoord(to);

        if (fromN != null && !fromN.isBlank()) q.put("from", fromN);
        if (toN   != null && !toN.isBlank())   q.put("to", toN);
        if (count != null && count > 0)        q.put("count", String.valueOf(count));
        if (datetime != null && !datetime.isBlank()) q.put("datetime", datetime);
        if (realtime) q.put("data_freshness", "realtime");

        // Réduire la taille des payloads
        q.put("disable_geojson", "true");
        q.put("depth", "2");

        String[] path = {"navitia", "journeys"};
        return primGetJson(path, q);
    }

    /**
     * Auto-complétion (front envoie "types=stop_area,stop_point,address,poi").
     */
    public Mono<JsonNode> places(String q, String types, Integer count) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("q", q);
        // Aligne avec le front → clé "types" en CSV
        if (types != null && !types.isBlank()) {
            params.put("types", types);
        }
        if (count != null && count > 0) {
            params.put("count", String.valueOf(count));
        }
        String[] path = {"navitia", "places"};
        return primGetJson(path, params)
                .onErrorResume(NotFoundOnPrimException.class, e ->
                        Mono.just(om.createObjectNode().set("places", om.createArrayNode()))
                )
                .onErrorResume(RuntimeException.class, e -> {
                    if (e.getMessage() != null && e.getMessage().startsWith("__PRIM_429__")) {
                        return Mono.just(om.createObjectNode().set("places", om.createArrayNode()));
                    }
                    return Mono.error(e);
                });
    }

    public Mono<JsonNode> departures(String idOrCoords,
                                     String startIso, // ex: 2025-10-20T21:30:00+02:00[Europe/Paris]
                                     int durationSec,
                                     boolean realtime) {

        String[] paths = buildDeparturesPaths(idOrCoords);
        String fromDatetime = toNavitiaDateTime(startIso);
        int dur = Math.max(60, durationSec);

        // une tentative
        java.util.function.Function<String, Mono<JsonNode>> tryOnce = path ->
                webClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path(path)
                                .queryParam("from_datetime", fromDatetime)
                                .queryParam("duration", dur)
                                .queryParam("data_freshness", realtime ? "realtime" : "base_schedule")
                                .build())
                        .retrieve()
                        .onStatus(HttpStatusCode::is4xxClientError, resp ->
                                resp.bodyToMono(String.class).defaultIfEmpty("")
                                        .flatMap(body -> {
                                            System.out.println("[PRIM departures 4xx] " + resp.statusCode()
                                                    + " path=" + path + " body=" + body);
                                            return Mono.error(new NotFoundOnPrimException("PRIM " + resp.statusCode()));
                                        })
                        )
                        .onStatus(HttpStatusCode::is5xxServerError, resp ->
                                Mono.error(new RuntimeException("PRIM 5xx on departures")))
                        .bodyToMono(JsonNode.class);

        // Tente primary, puis fallback si 404 ; sinon renvoie un array vide
        return tryOnce.apply(paths[0])
                .onErrorResume(NotFoundOnPrimException.class, e ->
                        tryOnce.apply(paths[1])
                                .onErrorResume(NotFoundOnPrimException.class, e2 ->
                                        Mono.just(om.createObjectNode().set("departures", om.createArrayNode()))
                                )
                );
    }

    private String buildDeparturesPath(String idOrCoords) {
        if (idOrCoords == null || idOrCoords.isBlank()) {
            throw new IllegalArgumentException("stop id/coords is blank");
        }
        String id = idOrCoords.trim();
        if (id.startsWith("stop_point")) {
            return "/navitia/coverage/fr-idf/stop_points/" + encode(id) + "/departures";
        } else if (id.startsWith("stop_area")) {
            return "/navitia/coverage/fr-idf/stop_areas/" + encode(id) + "/departures";
        } else if (id.matches("^-?\\d+(\\.\\d+)?;\\d+(\\.\\d+)?$")) {
            return "/navitia/coverage/fr-idf/coords/" + id + "/departures";
        } else {
            return "/navitia/coverage/fr-idf/stop_areas/" + encode(id) + "/departures";
        }
    }

    private static String encode(String s) {
        try { return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8); }
        catch (Exception e) { return s; }
    }

    private static final ZoneId PARIS_TZ = ZoneId.of("Europe/Paris");

    private static String toNavitiaDateTime(String isoOrNull) {
        ZonedDateTime zdt;
        if (isoOrNull != null && !isoOrNull.isBlank()) {
            try { zdt = ZonedDateTime.parse(isoOrNull).withZoneSameInstant(PARIS_TZ); }
            catch (Exception e) { zdt = ZonedDateTime.now(PARIS_TZ); }
        } else {
            zdt = ZonedDateTime.now(PARIS_TZ);
        }
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        return zdt.format(f);
    }

    /**
     * Primary sans coverage (pour rester homogène avec /navitia/journeys),
     * puis fallback en /coverage/fr-idf.
     */
    private String[] buildDeparturesPaths(String idOrCoords) {
        if (idOrCoords == null || idOrCoords.isBlank()) {
            throw new IllegalArgumentException("stop id/coords is blank");
        }
        String id = idOrCoords.trim();

        String primary;
        if (id.startsWith("stop_point")) {
            primary = "/navitia/stop_points/" + encode(id) + "/departures";
        } else if (id.startsWith("stop_area")) {
            primary = "/navitia/stop_areas/" + encode(id) + "/departures";
        } else if (id.matches("^-?\\d+(\\.\\d+)?;\\d+(\\.\\d+)?$")) {
            primary = "/navitia/coords/" + id + "/departures"; // lon;lat
        } else {
            primary = "/navitia/stop_areas/" + encode(id) + "/departures";
        }

        String fallback = primary.replaceFirst("^/navitia/", "/navitia/coverage/fr-idf/");

        return new String[]{ primary, fallback };
    }
}
