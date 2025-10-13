package com.example.demo.services;

import com.example.demo.config.NotFoundOnPrimException;
import com.example.demo.config.UpstreamPrimException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class TransportService {

    private final WebClient primClient;
    private final ObjectMapper om = new ObjectMapper();

    public TransportService(WebClient primWebClient) {
        this.primClient = primWebClient;
    }

    /**
     * Construit une requête PRIM en poussant chaque segment de path séparément
     * (les ':' de Navitia restent dans le segment et ne sont pas mal encodés).
     */
    public Mono<JsonNode> primGetJson(String[] pathSegments, Map<String, String> query) {
        return primClient.get()
                .uri(uriBuilder -> {
                    for (String seg : pathSegments) {
                        if (seg != null && !seg.isBlank()) {
                            uriBuilder.pathSegment(seg);
                        }
                    }
                    if (query != null) {
                        query.forEach(uriBuilder::queryParam);
                    }
                    return uriBuilder.build();
                })
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new NotFoundOnPrimException(body)))
                )
                .onStatus(HttpStatusCode::is5xxServerError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new UpstreamPrimException(body)))
                )
                .bodyToMono(String.class)
                .map(s -> {
                    try { return om.readTree(s); }
                    catch (Exception e) { throw new RuntimeException("Invalid JSON from PRIM", e); }
                });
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
     * "Sécurisé": essaie stop_point, si 404 → tente stop_area avec le même identifiant transformé.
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

    public Mono<JsonNode> searchPlaces(String q, String... types) {
    Map<String, String> qParams = new LinkedHashMap<>();
    qParams.put("q", q);
    if (types != null && types.length > 0) {
        for (String t : types) qParams.put("types[]", t); // Navitia accepte types[]=stop_area etc.
    }
    String[] path = {"navitia", "places"};
    return primGetJson(path, qParams);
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

        String[] path = {"navitia", "journeys"};
        return primGetJson(path, q);
    }

   public Mono<JsonNode> places(String q, String types, Integer count) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("q", q);
    // Navitia accepte plusieurs type[] ; on les envoie séparément si valeur CSV
    if (types != null && !types.isBlank()) {
        for (String t : types.split(",")) {
            String tt = t.trim();
            if (!tt.isEmpty()) params.put("type[]", tt);
        }
    }
    if (count != null && count > 0) {
        params.put("count", String.valueOf(count));
    }
    String[] path = {"navitia", "places"};
    return primGetJson(path, params);
} 

    public Mono<JsonNode> departures(String fromStopPointId, String datetimeIso, Integer durationSec, boolean realtime) {
        Map<String, String> q = new LinkedHashMap<>();
        // PRIM Navitia accepte soit /stop_points/{id}/departures, soit /departures?from=stop_point:IDFM:...
        // On passe par le paramètre 'from' pour rester homogène à ton code.
        q.put("from", fromStopPointId);
        if (datetimeIso != null && !datetimeIso.isBlank()) q.put("datetime", datetimeIso);
        if (durationSec != null && durationSec > 0) q.put("duration", String.valueOf(durationSec));
        if (realtime) q.put("data_freshness", "realtime");
        String[] path = {"navitia", "departures"};
        return primGetJson(path, q);
    }

    /** Calcule une fenêtre "fin de service": de 'datetime' (ou maintenant) jusqu'à J+1 03:59:59 Paris. */
    private static String endOfServiceIso(String startIso) {
        ZoneId PARIS = ZoneId.of("Europe/Paris");
        ZonedDateTime start = (startIso == null || startIso.isBlank())
                ? ZonedDateTime.now(PARIS)
                : ZonedDateTime.parse(startIso);
        ZonedDateTime end = start.withHour(3).withMinute(59).withSecond(59);
        if (!end.isAfter(start)) end = end.plusDays(1); // si on est déjà après 04h, prendre demain 03:59
        return end.toString();
    }

    private static int secondsBetween(String startIso, String endIso) {
        ZonedDateTime s = ZonedDateTime.parse(startIso);
        ZonedDateTime e = ZonedDateTime.parse(endIso);
        return (int) java.time.Duration.between(s, e).getSeconds();
    }

}
