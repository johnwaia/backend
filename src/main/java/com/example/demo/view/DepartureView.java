package com.example.demo.view;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DepartureView {
    public String lineCode;        // ex: "5"
    public String lineColor;       // ex: "#FF7E2E"
    public String textColor;       // ex: "#000000"
    public String network;         // ex: "RATP"
    public String company;         // ex: "RATP"

    public String headsign;        // ex: "Bobigny-Pablo-Picasso"
    public String direction;       // ex: "Bobigny Pablo Picasso (Bobigny)"
    public String stopPointId;     // ex: "stop_point:IDFM:22010"
    public String stopName;        // ex: "Bastille"

    public String departureIso;    // ex: "2025-10-11T18:56:00+02:00[Europe/Paris]"
    public String departureHHmm;   // ex: "18:56"
    public long inMinutes;         // ex: 2 (minutes restantes)
    public String dataFreshness;   // ex: "base_schedule" / "realtime"

    public DepartureView() {}
}
