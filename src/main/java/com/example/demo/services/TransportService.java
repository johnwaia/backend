package com.example.demo.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.ArrayList;
import java.util.List;

@Service
public class TransportService {

  private static final Logger log = LoggerFactory.getLogger(TransportService.class);

  private final WebClient primWebClient;
  private final ObjectMapper mapper = new ObjectMapper();

  public TransportService(WebClient primWebClient) {
    this.primWebClient = primWebClient;
  }

  /**
   * Récupère les stop_points d’une stop_area.
   * Utilise le filtre qui a fonctionné chez toi :
   *   GET /stop_points?filter=stop_area.id=stop_area:IDFM:463564&count=50
   */
  public List<String> stopPointsOfArea(String stopAreaId, int count) {
    try {
      MultiValueMap<String, String> qp = new LinkedMultiValueMap<>();
      qp.add("filter", "stop_area.id=" + stopAreaId);
      qp.add("count", String.valueOf(count));

      String body = primWebClient.get()
          .uri(uriBuilder -> uriBuilder.path("/stop_points").queryParams(qp).build())
          .retrieve()
          .onStatus(HttpStatusCode::isError, resp ->
              resp.bodyToMono(String.class).map(b -> {
                log.error("PRIM /stop_points error {} body={}", resp.statusCode(), b);
                return new IllegalStateException("PRIM call failed: " + resp.statusCode());
              }))
          .bodyToMono(String.class)
          .block();

      JsonNode root = mapper.readTree(body);
      List<String> ids = new ArrayList<>();
      JsonNode stopPoints = root.path("stop_points");
      if (stopPoints.isArray()) {
        for (JsonNode sp : stopPoints) {
          String id = sp.path("id").asText(null);
          if (id != null && !id.isBlank()) {
            ids.add(id);
          }
        }
      }
      return ids;
    } catch (WebClientResponseException e) {
      log.error("stopPointsOfArea({}) a échoué: {}", stopAreaId, e.toString());
      throw new IllegalStateException("PRIM call failed for stop_points", e);
    } catch (Exception e) {
      throw new IllegalStateException("Erreur lors de la récupération des stop_points", e);
    }
  }

  /**
   * Récupère les départs pour 1 stop_point en utilisant le chemin qui marche :
   *   GET /stop_points/{stop_point_id}/departures?count=N
   */
  public JsonNode departuresOfStopPoint(String stopPointId, int count) {
    try {
      String body = primWebClient.get()
          .uri(uriBuilder -> uriBuilder
              .path("/stop_points/{id}/departures")
              .queryParam("count", count)
              .build(stopPointId))
          .retrieve()
          .onStatus(HttpStatusCode::isError, resp ->
              resp.bodyToMono(String.class).map(b -> {
                log.error("PRIM /departures error {} body={}", resp.statusCode(), b);
                return new IllegalStateException("PRIM call failed: " + resp.statusCode());
              }))
          .bodyToMono(String.class)
          .block();

      return mapper.readTree(body);
    } catch (WebClientResponseException e) {
      log.error("Erreur /departures pour stop_point {} : {}", stopPointId, e.toString());
      throw new IllegalStateException("PRIM call failed: " + e.getStatusCode(), e);
    } catch (Exception e) {
      throw new IllegalStateException("Erreur lors de la récupération des départs", e);
    }
  }

  /**
   * Pipeline complet : stop_area -> liste de stop_points -> agrégation des départs.
   * @param stopAreaId ex: "stop_area:IDFM:463564"
   * @param countPerStopPoint nombre de départs par stop_point
   * @param maxStopPoints limite le nombre de stop_points interrogés
   */
  public JsonNode departuresFromStopArea(String stopAreaId, int countPerStopPoint, int maxStopPoints) {
    List<String> stopPoints = stopPointsOfArea(stopAreaId, 50);
    if (stopPoints.isEmpty()) {
      throw new IllegalStateException("Aucun stop_point trouvé pour " + stopAreaId);
    }

    // Limite éventuelle
    if (maxStopPoints > 0 && stopPoints.size() > maxStopPoints) {
      stopPoints = stopPoints.subList(0, maxStopPoints);
    }

    // Construire une structure d’agrégation simple:
    // { "stop_area": "...", "items": [ { "stop_point":"...", "departures":[...] }, ... ] }
    try {
      var root = mapper.createObjectNode();
      root.put("stop_area", stopAreaId);
      var items = mapper.createArrayNode();

      for (String spId : stopPoints) {
        try {
          JsonNode dep = departuresOfStopPoint(spId, countPerStopPoint);
          var item = mapper.createObjectNode();
          item.put("stop_point", spId);
          item.set("departures", dep.path("departures").isMissingNode()
              ? mapper.createArrayNode()
              : dep.get("departures"));
          items.add(item);
        } catch (Exception e) {
          // on log mais on continue pour les autres points
          log.error("Ignoré car échec pour stop_point {}: {}", spId, e.toString());
        }
      }

      root.set("items", items);
      return root;
    } catch (Exception e) {
      throw new IllegalStateException("Erreur d’agrégation des départs", e);
    }
  }
}
