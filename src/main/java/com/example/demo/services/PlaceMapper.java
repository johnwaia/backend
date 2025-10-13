package com.example.demo.services;

import com.example.demo.view.PlaceView;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

public class PlaceMapper {
    public static List<PlaceView> map(JsonNode root) {
        List<PlaceView> out = new ArrayList<>();
        if (root == null) return out;
        JsonNode places = root.get("places");
        if (places == null || !places.isArray()) return out;
        for (JsonNode p : places) {
            PlaceView v = new PlaceView();
            v.type = txt(p, "embedded_type");
            JsonNode emb = p.get(v.type);
            if (emb == null || emb.isNull()) continue;
            v.id = txt(emb, "id");
            v.name = txt(emb, "name");

            // coord
            JsonNode coord = emb.get("coord");
            if (coord != null && !coord.isNull()) {
                try {
                    v.lon = Double.valueOf(txt(coord, "lon"));
                    v.lat = Double.valueOf(txt(coord, "lat"));
                } catch (Exception ignored) {}
            }
            out.add(v);
        }
        return out;
    }

    private static String txt(JsonNode n, String f) {
        if (n == null) return null;
        JsonNode x = n.get(f);
        return (x == null || x.isNull()) ? null : x.asText();
    }
}
