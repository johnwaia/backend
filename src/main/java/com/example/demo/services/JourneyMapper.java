package com.example.demo.services;

import com.example.demo.view.JourneyView;
import com.example.demo.view.SectionView;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

public class JourneyMapper {
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter NAVITIA_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    public static List<JourneyView> mapJourneys(JsonNode root) {
        JsonNode journeys = root == null ? null : root.get("journeys");
        if (journeys == null || !journeys.isArray()) return List.of();

        List<JourneyView> list = new ArrayList<>();
        for (JsonNode j : journeys) {
            JourneyView v = new JourneyView();
            v.durationSec = j.path("duration").asLong(0);
            v.nbTransfers = j.path("nb_transfers").asInt(0);
            v.departureIso = toIso(j.path("departure_date_time").asText(null));
            v.arrivalIso   = toIso(j.path("arrival_date_time").asText(null));

            List<SectionView> secs = new ArrayList<>();
            JsonNode sections = j.get("sections");
            if (sections != null && sections.isArray()) {
                for (JsonNode s : sections) {
                    SectionView sv = new SectionView();
                    sv.type = text(s, "type");
                    sv.mode = text(s.path("mode"), "name");
                    if (sv.mode == null) sv.mode = text(s.path("display_informations"), "physical_mode");
                    JsonNode di = s.get("display_informations");
                    if (di != null && !di.isNull()) {
                        sv.lineCode  = text(di, "code");
                        sv.lineColor = hex(text(di, "color"));
                        sv.textColor = hex(text(di, "text_color"));
                    }
                    sv.fromName = placeName(s.get("from"));
                    sv.toName   = placeName(s.get("to"));
                    sv.departureIso = toIso(text(s, "departure_date_time"));
                    sv.arrivalIso   = toIso(text(s, "arrival_date_time"));
                    sv.durationSec  = s.path("duration").asLong(0);
                    secs.add(sv);
                }
            }
            v.sections = secs;
            list.add(v);
        }
        return list.stream()
                .sorted(Comparator.comparingLong(jv -> jv.durationSec))
                .collect(Collectors.toList());
    }

    private static String text(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode n = node.get(field);
        return (n == null || n.isNull()) ? null : n.asText();
    }
    private static String placeName(JsonNode place) {
        if (place == null || place.isNull()) return null;
        JsonNode sp = place.get("stop_point");
        JsonNode sa = place.get("stop_area");
        if (sp != null && !sp.isNull()) return text(sp, "name");
        if (sa != null && !sa.isNull()) return text(sa, "name");
        return text(place, "name");
    }
    private static String toIso(String navitia) {
        if (navitia == null || navitia.isBlank()) return null;
        LocalDateTime ldt = LocalDateTime.parse(navitia, NAVITIA_DT);
        return ZonedDateTime.of(ldt, PARIS).toString();
        }
    private static String hex(String s) {
        if (s == null || s.isBlank()) return null;
        if (s.startsWith("#")) return s;
        if (s.matches("(?i)^[0-9a-f]{6}$")) return "#" + s;
        return s;
    }
}
