package com.example.demo.controller;

import com.example.demo.services.TransportService;
import com.example.demo.services.JourneyMapper;
import com.example.demo.services.PlaceMapper;
import com.example.demo.view.JourneyView;
import com.example.demo.view.PlaceView;
import com.example.demo.view.SectionView;

import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import reactor.core.publisher.Mono;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@CrossOrigin(origins = "http://localhost:5173")
@RequestMapping("/api")
public class TransportController {

    private final TransportService transportService;

    public TransportController(TransportService transportService) {
        this.transportService = transportService;
    }

    /* ===================== Places (auto-complétion) ===================== */
    @GetMapping("/places")
    public Mono<ResponseEntity<List<PlaceView>>> searchPlaces(
            @RequestParam String q,
            @RequestParam(required = false, defaultValue = "stop_area,stop_point,address,poi") String types,
            @RequestParam(required = false, defaultValue = "5") Integer count
    ) {
        return transportService.places(q, types, count)
                .map(PlaceMapper::map)
                .map(ResponseEntity::ok);
    }

    /* ===================== Journeys (JSON PRIM brut) ===================== */
    @GetMapping("/journeys/raw")
    public Mono<ResponseEntity<JsonNode>> rawJourneys(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false) Integer count,
            @RequestParam(required = false) String datetime,
            @RequestParam(required = false, defaultValue = "true") boolean realtime
    ) {
        return transportService.journeys(from, to, count, datetime, realtime)
                .map(ResponseEntity::ok);
    }

    /* =========== Journeys (vues triées du plus rapide au plus lent) =========== */
    @GetMapping("/journeys")
    public Mono<ResponseEntity<List<JourneyView>>> journeys(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false, defaultValue = "5") Integer count,
            @RequestParam(required = false) String datetime,
            @RequestParam(required = false, defaultValue = "true") boolean realtime
    ) {
        return transportService.journeys(from, to, count, datetime, realtime)
                .map(JourneyMapper::mapJourneys)
                .map(ResponseEntity::ok);
    }

    /* ======= Résoudre texte -> ID/coord puis calculer journeys (front helper) ======= */
    @GetMapping("/resolve-journeys")
    public Mono<ResponseEntity<List<JourneyView>>> resolveJourneys(
            @RequestParam String fromQ,
            @RequestParam String toQ,
            @RequestParam(required = false, defaultValue = "5") Integer count,
            @RequestParam(required = false) String datetime,
            @RequestParam(required = false, defaultValue = "true") boolean realtime
    ) {
        Mono<String> fromIdMono = transportService.places(fromQ, "stop_point,stop_area,address,poi", 1)
                .map(PlaceMapper::map)
                .map(list -> list.isEmpty() ? null :
                        (list.get(0).id != null ? list.get(0).id :
                                (list.get(0).lon != null ? list.get(0).lon + ";" + list.get(0).lat : null)));

        Mono<String> toIdMono = transportService.places(toQ, "stop_point,stop_area,address,poi", 1)
                .map(PlaceMapper::map)
                .map(list -> list.isEmpty() ? null :
                        (list.get(0).id != null ? list.get(0).id :
                                (list.get(0).lon != null ? list.get(0).lon + ";" + list.get(0).lat : null)));

        return Mono.zip(fromIdMono, toIdMono)
                .flatMap(tuple -> {
                    String from = tuple.getT1();
                    String to = tuple.getT2();
                    if (from == null || to == null) {
                        return Mono.just(ResponseEntity.badRequest().build());
                    }
                    return transportService.journeys(from, to, count, datetime, realtime)
                            .map(JourneyMapper::mapJourneys)
                            .map(ResponseEntity::ok);
                });
    }

    /* ================= Dernier métro de la journée (fin de service) ================= */
    @GetMapping("/journeys/last-of-day")
    public Mono<ResponseEntity<List<JourneyView>>> lastMetroOfDay(
            @RequestParam String fromQ,
            @RequestParam String toQ,
            @RequestParam(required = false, defaultValue = "8") Integer count,
            @RequestParam(required = false) String datetime,
            @RequestParam(required = false, defaultValue = "true") boolean realtime
    ) {
        // 1) Résolution des lieux
        Mono<String> fromIdMono = transportService.places(fromQ, "stop_point,stop_area,address,poi", 1)
                .map(PlaceMapper::map)
                .map(list -> list.isEmpty() ? null :
                        (list.get(0).id != null ? list.get(0).id :
                                (list.get(0).lon != null ? list.get(0).lon + ";" + list.get(0).lat : null)));

        Mono<String> toIdMono = transportService.places(toQ, "stop_point,stop_area,address,poi", 1)
                .map(PlaceMapper::map)
                .map(list -> list.isEmpty() ? null :
                        (list.get(0).id != null ? list.get(0).id :
                                (list.get(0).lon != null ? list.get(0).lon + ";" + list.get(0).lat : null)));

        return Mono.zip(fromIdMono, toIdMono)
                .flatMap(tuple -> {
                    String from = tuple.getT1();
                    String to = tuple.getT2();
                    if (from == null || to == null) {
                        return Mono.just(ResponseEntity.badRequest().build());
                    }
                    int k = Math.max(count != null ? count : 8, 8);

                    // 2) On récupère des itinéraires candidats
                    return transportService.journeys(from, to, k, datetime, realtime)
                            .map(JourneyMapper::mapJourneys)
                            .flatMapMany(Flux::fromIterable)

                            // 3) Pour chaque itinéraire, vérifier si sa dernière section métro
                            //    correspond à la DERNIÈRE desserte de la journée pour cette ligne.
                            .flatMap(journey -> {
                                final SectionView lastMetro = findLastMetro(journey.sections);
                                if (lastMetro == null || lastMetro.fromStopPointId == null) {
                                    return Mono.empty(); // pas de métro sur ce trajet
                                }

                                final String startIso = (lastMetro.departureIso != null && !lastMetro.departureIso.isBlank())
                                        ? lastMetro.departureIso
                                        : (datetime != null && !datetime.isBlank() ? datetime : ZonedDateTime.now(PARIS_TZ).toString());

                                final String endIso = endOfServiceIso(startIso);
                                final int duration = Math.max(300, secondsBetween(startIso, endIso)); // >= 5 min

                                return transportService.departures(lastMetro.fromStopPointId, startIso, duration, realtime)
                                        .map(root -> {
                                            JsonNode deps = root.get("departures");
                                            ZonedDateTime bestTime = null;

                                            final String targetLineId = lastMetro.lineId;
                                            final String targetCode   = lastMetro.lineCode;
                                            final String targetDir    = lastMetro.direction;

                                            if (deps != null && deps.isArray()) {
                                                for (JsonNode d : deps) {
                                                    JsonNode di = d.get("display_informations");
                                                    if (di == null || di.isNull()) continue;

                                                    String physical = safeText(di, "physical_mode");
                                                    if (physical == null || !physical.toLowerCase().contains("metro")) continue;

                                                    String code = safeText(di, "code");
                                                    String dir  = safeText(di, "direction");
                                                    String lineId = null;
                                                    JsonNode line = di.get("line");
                                                    if (line != null && !line.isNull()) {
                                                        lineId = safeText(line, "id");
                                                    }

                                                    boolean match = false;
                                                    if (targetLineId != null && lineId != null) {
                                                        match = targetLineId.equals(lineId);
                                                    } else if (targetCode != null && code != null) {
                                                        match = targetCode.equalsIgnoreCase(code);
                                                    }
                                                    if (match && targetDir != null && dir != null) {
                                                        match = targetDir.equalsIgnoreCase(dir);
                                                    }
                                                    if (!match) continue;

                                                    String nav = safeText(d, "stop_date_time", "departure_date_time");
                                                    if (nav == null) continue;
                                                    ZonedDateTime zdt = parseNavitia(nav);
                                                    if (bestTime == null || zdt.isAfter(bestTime)) {
                                                        bestTime = zdt;
                                                    }
                                                }
                                            }

                                            // Conserver l'itinéraire uniquement si l'heure de départ de sa dernière section métro
                                            // correspond EXACTEMENT à la dernière desserte trouvée.
                                            if (bestTime != null) {
                                                ZonedDateTime itDep = parseIsoOrNow(lastMetro.departureIso);
                                                if (itDep.equals(bestTime)) {
                                                    return journey;
                                                }
                                            }
                                            return null;
                                        })
                                        .filter(Objects::nonNull);
                            })
                            .collectList()
                            .map(ResponseEntity::ok);
                });
    }

    /* ===================== Handlers 400 lisibles ===================== */
    @ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<Map<String, String>> handleBadRequest(Exception e) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "BAD_REQUEST");
        body.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    /* ============================ Helpers ============================ */

    private static final ZoneId PARIS_TZ = ZoneId.of("Europe/Paris");

    /** Retourne la dernière section "métro" d'un itinéraire (ou null). */
    private static SectionView findLastMetro(List<SectionView> sections) {
        if (sections == null) return null;
        for (int i = sections.size() - 1; i >= 0; i--) {
            SectionView s = sections.get(i);
            String mode = (s.mode == null ? "" : s.mode.toLowerCase());
            if ("public_transport".equals(s.type) && (mode.contains("métro") || mode.contains("metro"))) {
                return s;
            }
        }
        return null;
    }

    /** Fin de service = même jour (ou J+1) à 03:59:59 Europe/Paris. */
    private static String endOfServiceIso(String startIso) {
        ZonedDateTime start = parseIsoOrNow(startIso);
        ZonedDateTime end = start.withHour(3).withMinute(59).withSecond(59).withNano(0);
        if (!end.isAfter(start)) end = end.plusDays(1);
        return end.toString();
    }

    /** Différence en secondes entre deux instants ISO. */
    private static int secondsBetween(String startIso, String endIso) {
        return (int) Duration.between(parseIsoOrNow(startIso), parseIsoOrNow(endIso)).getSeconds();
    }

    /** Parse ISO (accepte "...[Europe/Paris]" ou local), fallback = now Paris. */
    private static ZonedDateTime parseIsoOrNow(String iso) {
        if (iso == null || iso.isBlank()) return ZonedDateTime.now(PARIS_TZ);
        try {
            return ZonedDateTime.parse(iso);
        } catch (Exception ignore) {
            try {
                return ZonedDateTime.of(LocalDateTime.parse(iso), PARIS_TZ);
            } catch (Exception e2) {
                return ZonedDateTime.now(PARIS_TZ);
            }
        }
    }

    /** Récupère un champ texte simple. */
    private static String safeText(JsonNode node, String field) {
        if (node == null) return null; JsonNode n = node.get(field);
        return (n == null || n.isNull()) ? null : n.asText();
    }

    /** Récupère un champ texte sous un parent. */
    private static String safeText(JsonNode node, String parent, String field) {
        if (node == null) return null;
        JsonNode p = node.get(parent);
        if (p == null || p.isNull()) return null;
        JsonNode f = p.get(field);
        return (f == null || f.isNull()) ? null : f.asText();
    }

    /** Parse un datetime Navitia "yyyyMMdd'T'HHmmss" en Europe/Paris. */
    private static ZonedDateTime parseNavitia(String nav) {
        java.time.format.DateTimeFormatter F = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        return ZonedDateTime.of(LocalDateTime.parse(nav, F), PARIS_TZ);
    }
}
