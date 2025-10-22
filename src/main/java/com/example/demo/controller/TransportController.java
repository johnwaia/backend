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
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@RestController
@CrossOrigin(origins = { "http://localhost:5173", "http://127.0.0.1:5173" })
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

    /* =========== Journeys (vues) =========== */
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

    /* ======= Résoudre texte -> ID/coord puis calculer journeys (helper front) ======= */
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

    /* ===================== Handlers 400 lisibles ===================== */
    @ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<Map<String, String>> handleBadRequest(Exception e) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "BAD_REQUEST");
        body.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    private static boolean sameMinute(ZonedDateTime a, ZonedDateTime b){
    if (a == null || b == null) return false;
    return a.truncatedTo(ChronoUnit.MINUTES)
            .equals(b.truncatedTo(ChronoUnit.MINUTES));
}

    /* ================= Dernier métro/RER de la journée ================= */
    @GetMapping("/journeys/last-of-day")
    public Mono<ResponseEntity<List<JourneyView>>> lastMetroOfDay(
            @RequestParam String fromQ,
            @RequestParam String toQ,
            @RequestParam(required = false, defaultValue = "8") Integer count,
            @RequestParam(required = false) String datetime,
            @RequestParam(required = false, defaultValue = "true") boolean realtime
    ) {
        // 1) Résolution des lieux (id Navitia ou coordonnées lon;lat)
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

                    final int k = Math.max(count != null ? count : 8, 8);

                    // 2) Itinéraires candidats
                    return transportService.journeys(from, to, k, datetime, realtime)
                            .map(JourneyMapper::mapJourneys)
                            .flatMapMany(Flux::fromIterable)

                            // 3) Pour chaque itinéraire, vérifier si SA dernière section Métro/RER
                            .flatMap(journey -> {
                                final SectionView lastMr = lastMetroOrRerSection(journey.sections);
                                if (lastMr == null) return Mono.empty(); // pas de métro/RER

                                // 0) Résoudre un stopId exploitable
                                Mono<String> stopIdMono;
                                if (lastMr.fromStopPointId != null && !lastMr.fromStopPointId.isBlank()) {
                                    stopIdMono = Mono.just(lastMr.fromStopPointId);
                                } else {
                                    // Fallback via places(stop_point|stop_area)
                                    final String query = (lastMr.fromName != null && !lastMr.fromName.isBlank())
                                            ? lastMr.fromName
                                            : (journey.sections != null && !journey.sections.isEmpty()
                                                ? journey.sections.get(0).fromName : null);
                                    if (query == null || query.isBlank()) return Mono.empty();

                                    stopIdMono = transportService.places(query, "stop_point,stop_area", 3)
                                            .map(PlaceMapper::map)
                                            .map(list -> {
                                                if (list.isEmpty()) return null;
                                                for (var p : list) {
                                                    if (p.id != null && p.id.startsWith("stop_point")) return p.id;
                                                }
                                                for (var p : list) {
                                                    if (p.id != null && p.id.startsWith("stop_area")) return p.id;
                                                }
                                                return null;
                                            });
                                }

                                // 1) Fenêtre temporelle
                                final String startIso = notBlank(lastMr.departureIso)
                                        ? lastMr.departureIso
                                        : (notBlank(datetime) ? datetime : ZonedDateTime.now(PARIS_TZ).toString());

                                final String endIso = endOfServiceIso(startIso);
                                final int durationSec = Math.max(300, secondsBetween(startIso, endIso)); // >= 5 min

                                // 2) Appel departures & matching
                                return stopIdMono
                                        .filter(Objects::nonNull)
                                        .flatMap(stopId ->
                                                transportService.departures(stopId, startIso, durationSec, realtime)
                                                        .flatMap(root -> {
                                                            JsonNode deps = root.get("departures");
                                                            ZonedDateTime latest = null;

                                                            final String targetLineId = emptyToNull(lastMr.lineId);
                                                            final String targetCode   = emptyToNull(lastMr.lineCode);
                                                            final String targetDir    = emptyToNull(lastMr.direction);

                                                            if (deps != null && deps.isArray()) {
                                                                for (JsonNode d : deps) {
                                                                    JsonNode di = d.get("display_informations");
                                                                    if (di == null || di.isNull()) continue;
                                                                    if (!isMetroOrRer(di)) continue;

                                                                    String code = safeText(di, "code");
                                                                    String dir  = safeText(di, "direction");
                                                                    String lineId = null;
                                                                    JsonNode line = di.get("line");
                                                                    if (line != null && !line.isNull()) {
                                                                        lineId = safeText(line, "id");
                                                                    }

                                                                    if (!sameLineAndDir(targetLineId, targetCode, targetDir, lineId, code, dir))
                                                                        continue;

                                                                    String nav = safeText(d, "stop_date_time", "departure_date_time");
                                                                    if (nav == null) continue;
                                                                    ZonedDateTime zdt = parseNavitia(nav);
                                                                    if (latest == null || zdt.isAfter(latest)) {
                                                                        latest = zdt;
                                                                    }
                                                                }
                                                            }

                                                            if (latest != null) {
                                                                ZonedDateTime itDep = parseIsoOrNow(lastMr.departureIso);
                                                                if (sameMinute(itDep, latest)) {
                                                                    return Mono.just(journey); // ✅ pas de null
                                                                }
                                                            }
                                                            return Mono.empty(); // ✅ pas de null
                                                        })
                                        );
                            })
                            .collectList()
                            .map(ResponseEntity::ok);
                });
    }

    /* ===================== Helpers ===================== */

    private static boolean notBlank(String s){ return s != null && !s.isBlank(); }
    private static String emptyToNull(String s){ return (s == null || s.isBlank()) ? null : s; }

    private static final ZoneId PARIS_TZ = ZoneId.of("Europe/Paris");

    private static String endOfServiceIso(String anyIso){
        // Fin de service: 03:59:59 du lendemain (IDFM)
        ZonedDateTime base = parseIsoOrNow(anyIso).withZoneSameInstant(PARIS_TZ);
        ZonedDateTime eod = base.toLocalDate().plusDays(1).atTime(3, 59, 59).atZone(PARIS_TZ);
        return eod.toString();
    }

    private static int secondsBetween(String isoStart, String isoEnd){
        ZonedDateTime a = parseIsoOrNow(isoStart);
        ZonedDateTime b = parseIsoOrNow(isoEnd);
        return (int) Duration.between(a, b).getSeconds();
    }

    private static ZonedDateTime parseIsoOrNow(String iso){
        if (iso == null || iso.isBlank()) return ZonedDateTime.now(PARIS_TZ);
        try {
            // supporte "2025-10-20T16:32+02:00[Europe/Paris]"
            return ZonedDateTime.parse(iso);
        } catch (Exception e) {
            return ZonedDateTime.now(PARIS_TZ);
        }
    }

    private static ZonedDateTime parseNavitia(String yyyymmddThhmmss){
        // "yyyyMMdd'T'HHmmss" en Europe/Paris
        DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        LocalDateTime ldt = LocalDateTime.parse(yyyymmddThhmmss, f);
        return ldt.atZone(PARIS_TZ);
    }

    private static String safeText(JsonNode node, String... path){
        if (node == null) return null;
        JsonNode cur = node;
        for (String p : path){
            cur = cur.get(p);
            if (cur == null || cur.isNull()) return null;
        }
        String s = cur.asText(null);
        return (s != null && !s.isBlank()) ? s : null;
    }

    private static boolean isMetroOrRer(JsonNode displayInfos){
        // On check d'abord physical_mode, sinon commercial_mode
        String physical = safeText(displayInfos, "physical_mode");
        String commercial = safeText(displayInfos, "commercial_mode");
        String s = (physical != null ? physical : commercial);
        if (s == null) return false;
        String p = s.toLowerCase(Locale.ROOT);
        // cas fréquents: "Metro", "Métro", "RER", "Rail", "Train", "RapidTransit", "Suburban rail"
        return p.contains("metro") || p.contains("métro") || p.contains("rer")
                || p.contains("rail") || p.contains("train")
                || p.contains("rapid") || p.contains("suburban");
    }

    private static boolean sameLineAndDir(
            String targetLineId, String targetCode, String targetDir,
            String lineId, String code, String dir
    ){
        boolean match = false;
        if (targetLineId != null && lineId != null) {
            match = targetLineId.equals(lineId);
        } else if (targetCode != null && code != null) {
            match = targetCode.equalsIgnoreCase(code);
        }
        if (match && targetDir != null && dir != null) {
            // certaines API renvoient "vers ..." -> comparer en ignorant casse/espaces
            match = targetDir.trim().equalsIgnoreCase(dir.trim());
        }
        return match;
    }

    // Dernière section de type Métro/RER (dans l’itinéraire)
    private static SectionView lastMetroOrRerSection(List<SectionView> sections){
        if (sections == null || sections.isEmpty()) return null;
        for (int i = sections.size() - 1; i >= 0; i--){
            SectionView s = sections.get(i);
            if (s == null) continue;
            if (!"public_transport".equalsIgnoreCase(s.type)) continue;
            String m = s.mode != null ? s.mode.toLowerCase(Locale.ROOT) : "";
            if (m.contains("rer") || m.contains("metro") || m.contains("métro")) {
                return s;
            }
        }
        return null;
    }

    

}
