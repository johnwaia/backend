package com.example.demo.controller;

import com.example.demo.services.TransportService;
import com.example.demo.services.JourneyMapper;
import com.example.demo.services.PlaceMapper;
import com.example.demo.view.JourneyView;
import com.example.demo.view.PlaceView;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import reactor.core.publisher.Mono;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TransportController {

    private final TransportService transportService;
    private final ObjectMapper om = new ObjectMapper();

    public TransportController(TransportService transportService) {
        this.transportService = transportService;
    }

    /* -------- Places (auto-complétion / recherche de lieux) -------- */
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

    /* -------- Journeys (JSON PRIM brut) -------- */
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

    /* -------- Journeys (vue simplifiée, triée du plus rapide au plus lent) -------- */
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
                .map(list -> {
                    list.sort(Comparator.comparingLong(j -> j.durationSec));
                    return ResponseEntity.ok(list);
                });
    }

    /* -------- Résoudre texte -> ID/coord puis calculer journeys -------- */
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
                                (list.get(0).lon != null ? list.get(0).lon + "," + list.get(0).lat : null)));

        Mono<String> toIdMono = transportService.places(toQ, "stop_point,stop_area,address,poi", 1)
                .map(PlaceMapper::map)
                .map(list -> list.isEmpty() ? null :
                        (list.get(0).id != null ? list.get(0).id :
                                (list.get(0).lon != null ? list.get(0).lon + "," + list.get(0).lat : null)));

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

    /* -------- Handlers 400 pour erreurs de binding lisibles -------- */
    @ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class })
    public ResponseEntity<Map<String, String>> handleBadRequest(Exception e) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("error", "BAD_REQUEST");
        body.put("message", e.getMessage());
        return ResponseEntity.badRequest().body(body);
    }
}
