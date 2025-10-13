package com.example.demo.view;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class JourneyView {
    public String departureIso;     // départ (ISO Europe/Paris)
    public String arrivalIso;       // arrivée (ISO Europe/Paris)
    public long durationSec;        // durée totale en secondes
    public int nbTransfers;         // nb de correspondances
    public List<SectionView> sections; // étapes de l'itinéraire
}
