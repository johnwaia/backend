package com.example.demo.view;

public class SectionView {
    public String type;           // "public_transport", "street_network", ...
    public String mode;           // "Métro", "Bus", "RER", ...

    public String lineCode;       // ex "8", "A", "T3a", "27"
    public String lineColor;      // ex "#D282BE"
    public String textColor;      // ex "#000000"

    public String fromName;
    public String toName;
    public String departureIso;   // ISO zoné "2025-10-13T11:37+02:00[Europe/Paris]"
    public String arrivalIso;
    public long   durationSec;

    // nouveaux champs utiles pour "dernier métro de la journée"
    public String fromStopPointId;  // stop_point:IDFM:...
    public String toStopPointId;    // stop_point:IDFM:...
    public String lineId;           // line:IDFM:...
    public String direction;        // headsign/direction (Navitia display_informations.direction)
}
