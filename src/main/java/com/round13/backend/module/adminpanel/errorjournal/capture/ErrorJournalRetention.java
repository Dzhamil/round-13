package com.round13.backend.module.adminpanel.errorjournal.capture;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

@Component
@RequiredArgsConstructor
public class ErrorJournalRetention {
    private static final Logger log = LoggerFactory.getLogger(ErrorJournalRetention.class);
    private final JdbcClient jdbc;

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT1H")
    public void clean() { cleanBefore(OffsetDateTime.now().minusDays(15)); }

    public int cleanBefore(OffsetDateTime cutoff) {
        int deleted = jdbc.sql("DELETE FROM critical_error_events WHERE occurred_at < :cutoff")
                .param("cutoff", cutoff).update();
        if (deleted > 0) log.info("diagnostic_retention deleted={} cutoff={}", deleted, cutoff);
        return deleted;
    }
}
