package com.example.demo.services;

import com.example.demo.view.DepartureView;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class DepartureMapper {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter NAVITIA_DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    public static List<DepartureView> toViews(JsonNode root) {
        List<DepartureView> out = new ArrayList<>();
        if (root == null) return out;
        JsonNode deps = root.get("departures");
        if (deps == null || !deps.isArray()) return out;

        ZonedDateTime now = ZonedDateTime.now(PARIS);

        for (JsonNode d : deps) {
            DepartureView v = new DepartureView();

            // stop point
            JsonNode sp = d.path("stop_point");
            v.stopPointId = txt(sp, "id");
            v.stopName    = txt(sp, "name");

            // display info
            JsonNode di = d.path("display_informations");
            v.lineCode  = txt(di, "code");
            v.lineColor = hexOrNull(txt(di, "color"));
            v.textColor = hexOrNull(txt(di, "text_color"));
            v.headsign  = txt(di, "headsign");
            v.direction = txt(di, "direction");
            v.network   = txt(di, "network");
            v.company   = txt(di, "company");

            // time
            JsonNode sdt = d.path("stop_date_time");
            String dtStr = txt(sdt, "departure_date_time");
            v.dataFreshness = txt(sdt, "data_freshness");

            if (dtStr != null && !dtStr.isBlank()) {
                LocalDateTime ldt = LocalDateTime.parse(dtStr, NAVITIA_DT);
                ZonedDateTime zdt = ldt.atZone(PARIS);
                v.departureIso  = zdt.toString();
                v.departureHHmm = zdt.format(HHMM);
                v.inMinutes     = Math.max(0, Duration.between(now, zdt).toMinutes());
            } else {
                v.departureIso  = null;
                v.departureHHmm = null;
                v.inMinutes     = -1;
            }

            out.add(v);
        }
        return out;
    }

    private static String txt(JsonNode node, String field) {
        JsonNode n = node == null ? null : node.get(field);
        return (n == null || n.isNull()) ? null : n.asText();
    }

    private static String hexOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        // Navitia envoie "FF7E2E" → on renvoie "#FF7E2E"
        if (s.startsWith("#")) return s;
        if (s.matches("(?i)^[0-9a-f]{6}$")) return "#" + s;
        return s;
    }
}
