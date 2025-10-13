package com.example.demo.view;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class SectionView {
    public String type;         // "public_transport", "walking", ...
    public String mode;         // "Metro", "RER", "Bus", ...
    public String lineCode;
    public String lineColor;
    public String textColor;
    public String fromName;
    public String toName;
    public String departureIso;
    public String arrivalIso;
    public long durationSec;
}
