// src/main/java/com/example/demo/view/DepartureView.java
package com.example.demo.view;

import java.time.ZonedDateTime;

public record DepartureView(
        String line,          // "5"
        String headsign,      // "Bobigny-Pablo-Picasso"
        String direction,     // "Bobigny Pablo Picasso (Bobigny)"
        ZonedDateTime dateTime, // date/heure locale
        long inMinutes,       // "dans 3 min"
        String bgColor,       // "#FF7E2E"
        String textColor,     // "#000000"
        boolean realtime      // true si temps réel
) {}
