package com.example.demo.view;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class PlaceView {
    public String id;          // ex: "stop_area:IDFM:34342"
    public String name;        // "Bastille"
    public String type;        // "stop_area" | "stop_point" | "address" | "poi" | "administrative_region"
    public Double lon;         // 2.369
    public Double lat;         // 48.853
}
