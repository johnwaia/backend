package com.example.demo.controller;

import com.example.demo.config.NotFoundOnPrimException;
import com.example.demo.config.UpstreamPrimException;
import com.example.demo.services.TransportService;
import com.example.demo.services.DepartureMapper;
import com.example.demo.view.DepartureView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.List;

@RestController
@RequestMapping("/api")
public class TransportController {

    private final TransportService transportService;
    private final ObjectMapper om = new ObjectMapper();

    public TransportController(TransportService transportService) {
        this.transportService = transportService;
    }

    /**
     * Ex: GET /api/stop-point/stop_point:IDFM:22010/departures?count=3
     * Renvoie le JSON PRIM brut.
     */
    @GetMapping("/stop-point/{stopPointId}/departures")
    public Mono<ResponseEntity<JsonNode>> departuresOfStopPoint(
            @PathVariable String stopPointId,
            @RequestParam(defaultValue = "3") int count
    ) {
        return transportService.departuresFromStopPointReactive(stopPointId, count)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
    }

    /**
     * Ex: GET /api/stop-area/stop_area:IDFM:12345/departures?count=5
     * Renvoie le JSON PRIM brut.
     */
    @GetMapping("/stop-area/{stopAreaId}/departures")
    public Mono<ResponseEntity<JsonNode>> departuresOfStopArea(
            @PathVariable String stopAreaId,
            @RequestParam(defaultValue = "3") int count
    ) {
        return transportService.departuresFromStopAreaReactive(stopAreaId, count)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
    }

    // Recherche de stop_areas (utilisé par index.html)
        @GetMapping("/stop-areas")
        public Mono<ResponseEntity<JsonNode>> searchStopAreas(
                @RequestParam String q,
                @RequestParam(defaultValue = "8") int count
        ) {
        // on réutilise searchPlaces côté service avec le type "stop_area"
        return transportService.searchPlaces(q, "stop_area")
                .map(ResponseEntity::ok)
                .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(com.example.demo.config.UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
        }

        // Endpoint "smart": l'utilisateur tape n'importe quoi (nom, 22010, stop_point:IDFM:22010, stop_area:IDFM:71033)
        @GetMapping(value = "/resolve", produces = "application/json; charset=UTF-8")
        public Mono<ResponseEntity<Object>> resolveAndRoute(
                @RequestParam String q,
                @RequestParam(defaultValue = "6") int count
        ) {
        String raw = q == null ? "" : q.trim();

        // 1) ID complet stop_point → départs (DTO)
        if (raw.startsWith("stop_point:")) {
                return transportService.departuresFromStopPointReactive(raw, count)
                        .map(com.example.demo.services.DepartureMapper::toViews)              // Mono<List<DepartureView>>
                        .map(list -> ResponseEntity.ok((Object) list))                        // ResponseEntity<Object>
                        .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class,
                                ex -> Mono.just(ResponseEntity.status(404).body((Object) safeJson(ex.getBody(), "upstream_not_found"))))
                        .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                                ex -> Mono.just(ResponseEntity.status(502).body((Object) safeJson(ex.getBody(), "upstream_error"))));
        }

        // 2) ID complet stop_area → liste des stop_points
        if (raw.startsWith("stop_area:")) {
                return transportService.stopPointsOfArea(raw, 200)                            // Mono<JsonNode>
                        .map(json -> ResponseEntity.ok((Object) json))                        // ResponseEntity<Object>
                        .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class,
                                ex -> Mono.just(ResponseEntity.status(404).body((Object) safeJson(ex.getBody(), "upstream_not_found"))))
                        .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                                ex -> Mono.just(ResponseEntity.status(502).body((Object) safeJson(ex.getBody(), "upstream_error"))));
        }

        // 3) Numérique "22010" → tenter comme stop_point:IDFM:22010, sinon fallback en stop_area
        if (raw.matches("^\\d{4,6}$")) {
                String sp = "stop_point:IDFM:" + raw;
                return transportService.departuresFromStopPointReactive(sp, count)
                        .map(com.example.demo.services.DepartureMapper::toViews)              // Mono<List<DepartureView>>
                        .map(list -> ResponseEntity.ok((Object) list))                        // ResponseEntity<Object>
                        .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class, ex ->
                                transportService.stopPointsOfArea("stop_area:IDFM:" + raw, 200)
                                        .map(json -> ResponseEntity.ok((Object) json))
                                        .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class,
                                                ex2 -> Mono.just(ResponseEntity.status(404).body((Object) safeJson(ex.getBody(), "upstream_not_found"))))
                                        .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                                                ex2 -> Mono.just(ResponseEntity.status(502).body((Object) safeJson(ex.getBody(), "upstream_error"))))
                        )
                        .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                                ex -> Mono.just(ResponseEntity.status(502).body((Object) safeJson(ex.getBody(), "upstream_error"))));
        }

        // 4) Nom libre → renvoyer les "places" (stop_area + stop_point)
        return transportService.searchPlaces(raw, "stop_area", "stop_point")              // Mono<JsonNode>
                .map(json -> ResponseEntity.ok((Object) json))
                .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class,
                        ex -> Mono.just(ResponseEntity.status(404).body((Object) safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                        ex -> Mono.just(ResponseEntity.status(502).body((Object) safeJson(ex.getBody(), "upstream_error"))));
        }



    /**
     * Endpoint "safe" : tente stop_point puis fallback stop_area si 404.
     * Ex: GET /api/departures?id=stop_point:IDFM:22010&count=3
     */
    @GetMapping("/departures")
    public Mono<ResponseEntity<JsonNode>> safeDepartures(
            @RequestParam String id,
            @RequestParam(defaultValue = "3") int count
    ) {
        return transportService.safeDepartures(id, count)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
    }

    /**
     * Recherche d'objets (places) pour découvrir les bons IDs (stop_area/stop_point…).
     * Ex: GET /api/places?q=Gare%20de%20Lyon&types=stop_area,stop_point
     */
    @GetMapping("/places")
    public Mono<ResponseEntity<JsonNode>> searchPlaces(
            @RequestParam String q,
            @RequestParam(required = false) String types
    ) {
        String[] typeArr = types == null ? new String[0] : types.split(",");
        return transportService.searchPlaces(q, typeArr)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
    }

    /**
     * Liste les stop_points d'une stop_area.
     * Ex: GET /api/stop-area/stop_area:IDFM:463564/stop-points?count=200
     */
    @GetMapping("/stop-area/{stopAreaId}/stop-points")
    public Mono<ResponseEntity<JsonNode>> stopPointsOfArea(
            @PathVariable String stopAreaId,
            @RequestParam(defaultValue = "100") int count
    ) {
        return transportService.stopPointsOfArea(stopAreaId, count)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).body(safeJson(ex.getBody(), "upstream_not_found"))))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).body(safeJson(ex.getBody(), "upstream_error"))));
    }

    /**
     * Vue simplifiée (DTO) pour affichage côté front/app.
     * Ex: GET /api/stop-point/stop_point:IDFM:22010/departures/views?count=3
     */
    @GetMapping("/stop-point/{stopPointId}/departures/views")
    public Mono<ResponseEntity<List<DepartureView>>> departuresOfStopPointViews(
            @PathVariable String stopPointId,
            @RequestParam(defaultValue = "3") int count
    ) {
        return transportService.departuresFromStopPointReactive(stopPointId, count)
                .map(DepartureMapper::toViews)
                .map(ResponseEntity::ok)
                .onErrorResume(NotFoundOnPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(404).build()))
                .onErrorResume(UpstreamPrimException.class, ex ->
                        Mono.just(ResponseEntity.status(502).build()));
    }

    /**
     * Mini rendu HTML (cartes) pour voir joli sans front.
     * Ex: GET /api/stop-point/stop_point:IDFM:22010/departures/html?count=6
     */
    // --- TABLEAU HTML LISIBLE PAR LES UTILISATEURS ---
    @GetMapping(value = "/stop-point/{stopPointId}/departures/table", produces = "text/html; charset=UTF-8")
    public Mono<String> departuresTable(
            @PathVariable String stopPointId,
            @RequestParam(defaultValue = "10") int count
    ) {
        return transportService.departuresFromStopPointReactive(stopPointId, count)
                .map(com.example.demo.services.DepartureMapper::toViews)
                .map(list -> {
                    // Tri par "dans X min"
                    list.sort(java.util.Comparator.comparingLong(v -> v.inMinutes < 0 ? Long.MAX_VALUE : v.inMinutes));

                    StringBuilder sb = new StringBuilder();
                    sb.append("""
    <!doctype html><html lang="fr"><head>
    <meta charset="utf-8"/>
    <meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>Prochains départs</title>
    <style>
    body{font-family:system-ui,-apple-system,Segoe UI,Roboto,Ubuntu; margin:24px; background:#f6f7f9;}
    .container{max-width:1000px;margin:0 auto;}
    h1{margin:0 0 16px 0;}
    .table{width:100%;border-collapse:separate;border-spacing:0;background:#fff;border-radius:12px;overflow:hidden;box-shadow:0 4px 16px rgba(0,0,0,.06)}
    thead th{font-size:14px;text-align:left;background:#f0f3f7;padding:12px 14px;border-bottom:1px solid #e5e9f0;}
    tbody td{padding:12px 14px;border-bottom:1px solid #eef2f7;vertical-align:middle;}
    .badge{display:inline-flex;align-items:center;gap:8px;font-weight:700;padding:4px 10px;border-radius:999px;color:#000;background:#eee}
    .line{display:inline-block;min-width:36px;text-align:center;border-radius:999px;padding:4px 10px;font-weight:700}
    .meta{color:#555}
    @media (max-width:700px){
      .hide-sm{display:none}
    }
    .empty{padding:16px}
    </style>
    </head><body><div class="container">
    <h1>Prochains départs</h1>
    <table class="table" aria-label="Prochains départs">
      <thead>
        <tr>
          <th>Heure</th>
          <th>Dans</th>
          <th>Ligne</th>
          <th class="hide-sm">Réseau</th>
          <th>Destination</th>
          <th class="hide-sm">Arrêt</th>
        </tr>
      </thead>
      <tbody>
    """);
                    if (list.isEmpty()) {
                        sb.append("<tr><td colspan='6' class='empty'>Aucun départ</td></tr>");
                    } else {
                        for (var v : list) {
                            String bg = v.lineColor != null ? v.lineColor : "#000000";
                            String fg = v.textColor != null ? v.textColor : "#ffffff";
                            String line = safe(v.lineCode);
                            String net  = safe(v.network != null ? v.network : (v.company != null ? v.company : ""));
                            String head = safe(v.headsign != null ? v.headsign : v.direction);
                            String stop = safe(v.stopName);
                            String hhmm = safe(v.departureHHmm != null ? v.departureHHmm : "—");
                            String mins = v.inMinutes >= 0 ? (v.inMinutes + " min") : "—";

                            sb.append("<tr>");
                            sb.append("<td>").append(hhmm).append("</td>");
                            sb.append("<td>").append(mins).append("</td>");
                            sb.append("<td><span class='line' style='background:")
                              .append(bg).append(";color:").append(fg).append("'>")
                              .append(line).append("</span></td>");
                            sb.append("<td class='hide-sm'><span class='meta'>").append(net).append("</span></td>");
                            sb.append("<td>").append(head).append("</td>");
                            sb.append("<td class='hide-sm'><span class='meta'>").append(stop).append("</span></td>");
                            sb.append("</tr>");
                        }
                    }
                    sb.append("""
      </tbody>
    </table>
    <p class="meta">Astuce : ajoute <code>?count=20</code> pour plus de lignes.</p>
    </div></body></html>
    """);
                    return sb.toString();
                })
                .onErrorResume(com.example.demo.config.NotFoundOnPrimException.class,
                        ex -> Mono.just(htmlError("Aucun objet trouvé côté PRIM.")))
                .onErrorResume(com.example.demo.config.UpstreamPrimException.class,
                        ex -> Mono.just(htmlError("Erreur amont PRIM.")));
    }

    // Helpers HTML
    private static String safe(String s){
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }
    private static String htmlError(String msg){
        return "<!doctype html><html><body style='font-family:system-ui;margin:24px'>" +
              "<h1>Erreur</h1><p>"+ safe(msg) +"</p></body></html>";
    }

    /** Helper: renvoie le JSON PRIM si dispo, sinon un petit JSON d'erreur local. */
    private JsonNode safeJson(String body, String fallbackReason) {
        try {
            if (body != null && !body.isBlank()) {
                return om.readTree(body);
            }
        } catch (Exception ignored) { }
        ObjectNode node = om.createObjectNode();
        node.put("error", fallbackReason);
        return node;
    }

    /** HTML-escape minimaliste pour le rendu. */
    private static String escape(String s){
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");
    }
}
