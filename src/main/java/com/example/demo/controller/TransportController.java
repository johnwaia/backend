package com.example.demo.controller;

import com.example.demo.services.TransportService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TransportController {

  private final TransportService transportService;

  public TransportController(TransportService transportService) {
    this.transportService = transportService;
  }

  /**
   * Exemple :
   *   GET /api/departures?stopAreaId=stop_area:IDFM:463564&count=3&maxStopPoints=5
   */
  @GetMapping("/departures")
  public ResponseEntity<JsonNode> departures(
      @RequestParam String stopAreaId,
      @RequestParam(defaultValue = "3") int count,
      @RequestParam(defaultValue = "10") int maxStopPoints) {

    JsonNode result = transportService.departuresFromStopArea(stopAreaId, count, maxStopPoints);
    return ResponseEntity.ok(result);
  }

  /**
   * Directement sur un stop_point si tu l’as déjà :
   *   GET /api/stop-point/stop_point:IDFM:22010/departures?count=3
   */
  @GetMapping("/stop-point/{stopPointId}/departures")
  public ResponseEntity<JsonNode> departuresOfStopPoint(
      @PathVariable String stopPointId,
      @RequestParam(defaultValue = "3") int count) {

    JsonNode result = transportService.departuresOfStopPoint(stopPointId, count);
    return ResponseEntity.ok(result);
  }
}
