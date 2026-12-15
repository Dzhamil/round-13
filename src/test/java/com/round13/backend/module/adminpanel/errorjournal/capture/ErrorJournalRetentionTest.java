package com.round13.backend.module.adminpanel.errorjournal.capture;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.time.OffsetDateTime;
import static org.assertj.core.api.Assertions.assertThat;

class ErrorJournalRetentionTest {
    @Test void removesOnlyEventsOlderThanFifteenDaysIncludingResolvedEvents() {
        var jdbc = JdbcClient.create(new DriverManagerDataSource("jdbc:h2:mem:retention;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.sql("CREATE TABLE critical_error_events (occurred_at TIMESTAMP WITH TIME ZONE, status VARCHAR(16))").update();
        var now = OffsetDateTime.now();
        for (var item : new Object[][] {{now.minusDays(16), "OPEN"}, {now.minusDays(16), "RESOLVED"},
                {now.minusDays(15), "OPEN"}, {now, "OPEN"}}) {
            jdbc.sql("INSERT INTO critical_error_events VALUES (:time, :status)")
                    .param("time", item[0]).param("status", item[1]).update();
        }
        assertThat(new ErrorJournalRetention(jdbc).cleanBefore(now.minusDays(15))).isEqualTo(2);
        assertThat(jdbc.sql("SELECT count(*) FROM critical_error_events").query(Integer.class).single()).isEqualTo(2);
    }
}
