package com.round13.backend.module.adminpanel.errorjournal.capture;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/** Bounded admission before database work; diagnostics cannot become a write flood. */
@Component
public class ClientDiagnosticRateLimiter {
    private final Map<String, Integer> origins = new HashMap<>();
    private long minute = -1;
    private int total;
    private long day = -1;
    private int dailyTotal;

    public synchronized void acquire(String origin) {
        long current = Clock.systemUTC().millis() / 60_000;
        if (day != current / 1440) { day = current / 1440; dailyTotal = 0; }
        if (minute != current) { origins.clear(); total = 0; minute = current; }
        int hits = origins.getOrDefault(origin, 0);
        if (total >= 300 || hits >= 30 || dailyTotal >= 5000) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Diagnostic rate limit");
        }
        total++;
        dailyTotal++;
        origins.put(origin, hits + 1);
    }
}
