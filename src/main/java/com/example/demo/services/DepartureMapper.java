// src/main/java/com/example/demo/services/DepartureMapper.java
package com.example.demo.services;

import com.example.demo.view.DepartureView;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

public final class DepartureMapper {
    private DepartureMapper() {}

    private static final DateTimeFormatter NAVITIA_FMT =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    public static List<DepartureView> mapDepartures(Object primResponse) {
        // Ici, pars(e) ta réponse PRIM telle que tu la reçois.
        // Si tu utilises déjà un POJO pour la réponse, remplace par des getters.
        // Exemple avec JsonNode (si tu as Jackson):
        //
        // JsonNode root = (JsonNode) primResponse;
        // JsonNode items = root.path("items");
        //
        // Ci-dessous, je montre une version "pseudo-code" à adapter.
        return extractDepartures(primResponse)
                .map(dep -> {
                    String line = get(dep, "display_informations.code");
                    String headsign = get(dep, "display_informations.headsign");
                    String direction = get(dep, "display_informations.direction");
                    String hex = "#" + safeHex(get(dep, "display_informations.color"));
                    String textHex = "#" + safeHex(get(dep, "display_informations.text_color"));
                    String rawDate = get(dep, "stop_date_time.departure_date_time"); // ex: 20251003T201000
                    String freshness = get(dep, "stop_date_time.data_freshness");     // "realtime" ou "base_schedule"

                    LocalDateTime ldt = LocalDateTime.parse(rawDate, NAVITIA_FMT);
                    ZonedDateTime zdt = ldt.atZone(PARIS);

                    long mins = Duration.between(ZonedDateTime.now(PARIS), zdt).toMinutes();

                    return new DepartureView(
                            line,
                            headsign,
                            direction,
                            zdt,
                            mins,
                            hex,
                            textHex,
                            "realtime".equalsIgnoreCase(freshness)
                    );
                })
                .sorted(Comparator.comparing(DepartureView::dateTime))
                .toList();
    }

    // ---- helpers (à implémenter selon ton type de réponse) ----
    private static Stream<Object> extractDepartures(Object primResponse) {
        // Retourne un Stream de "departure" (chaque objet de la clé "departures")
        // Exemple si tu utilises JsonNode:
        // return StreamSupport.stream(root.path("items").spliterator(), false)
        //        .flatMap(item -> StreamSupport.stream(item.path("departures").spliterator(), false))
        //        .map(node -> (Object) node);
        throw new UnsupportedOperationException("Implémente extractDepartures en fonction de ton modèle JSON");
    }

    private static String get(Object node, String dottedPath) {
        // Récupère une string dans l’objet JSON/POJO via un "dotted path".
        // Implémente selon ta stack (JsonNode, Map, POJO…)
        throw new UnsupportedOperationException("Implémente get(...) en fonction de ton modèle JSON");
    }

    private static String safeHex(String s) {
        if (s == null || s.isBlank()) return "000000";
        // Les couleurs PRIM arrivent sans "#", on le rajoute plus haut.
        return s.trim().replace("#", "");
    }
}
